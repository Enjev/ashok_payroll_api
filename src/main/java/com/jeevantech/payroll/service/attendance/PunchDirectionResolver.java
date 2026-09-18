package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns a day's raw punches into the one IN / OUT pair the attendance rules are measured against.
 *
 * <p>Two things make the direction stored on a punch untrustworthy, and both are handled here
 * rather than at ingest, so that punches already sitting in {@code emp_attend_raw_punch} — imported
 * from a spreadsheet, or synced before a device was registered — are corrected on the next
 * recompute instead of needing a backfill:
 *
 * <ol>
 *   <li><b>The device knows better than the payload.</b> A terminal configured as an IN reader
 *       records arrivals even when the firmware stamps every record {@code OUT}. The registered
 *       {@code device_type} therefore overrides whatever the machine logged: {@code IN} forces IN,
 *       {@code OUT} forces OUT.</li>
 *   <li><b>Two-way terminals often report one direction for everything.</b> An
 *       {@code IN_AND_OUT} device that logs all four of the day's taps as {@code in} carries no
 *       usable direction at all. When a day's freely-directioned punches are unanimous like that,
 *       the earliest becomes the IN and the latest becomes the OUT.</li>
 * </ol>
 *
 * <p>Derivation is deliberately confined to punches whose device could have emitted either
 * direction. A day holding only punches from a terminal explicitly typed IN still reports a missing
 * OUT, because inventing a departure time from a device that cannot record departures would turn an
 * anomaly HR should see into a silently complete day.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PunchDirectionResolver {

    public static final String IN  = "IN";
    public static final String OUT = "OUT";

    /** Device types that pin a punch's direction regardless of what the machine reported. */
    private static final String TYPE_IN  = "IN";
    private static final String TYPE_OUT = "OUT";

    /** The device registry is a handful of rows and is read once per punch pair; cache it briefly. */
    private static final long CACHE_TTL_MILLIS = 60_000L;

    private final AttendanceDeviceRepository deviceRepository;

    private volatile Map<String, String> cachedTypeByKey;
    private volatile long cachedAtMillis;

    /**
     * The IN / OUT pair for a day, after device overrides and unanimous-day derivation.
     *
     * @param firstIn earliest resolved IN, or null when the day has none
     * @param lastOut latest resolved OUT, or null when the day has none
     * @param derived true when the pair came from ordering rather than recorded directions —
     *                surfaced so callers can log or display why a day reads the way it does
     */
    public record PunchPair(LocalDateTime firstIn, LocalDateTime lastOut, boolean derived) {
        public static PunchPair empty() {
            return new PunchPair(null, null, false);
        }
    }

    /**
     * Normalises one punch's direction using its device, for use at ingest so newly stored rows
     * already carry the right value.
     *
     * @return {@link #IN} or {@link #OUT} — never null, and never a mixed-case variant
     */
    public String resolveDirection(String rawDeviceId, String loggedDirection) {
        String deviceType = deviceTypeFor(rawDeviceId);
        if (TYPE_IN.equalsIgnoreCase(deviceType))  return IN;
        if (TYPE_OUT.equalsIgnoreCase(deviceType)) return OUT;
        return normalise(loggedDirection);
    }

    /**
     * Resolves the day's pair. Punches may arrive in any order and may carry any casing.
     */
    public PunchPair resolvePair(List<EmpAttendRawPunch> punches) {
        if (punches == null || punches.isEmpty()) {
            return PunchPair.empty();
        }

        List<Resolved> resolved = new ArrayList<>(punches.size());
        for (EmpAttendRawPunch p : punches) {
            if (p.getPunchTime() == null) {
                continue;
            }
            String deviceType = deviceTypeFor(p.getDeviceId());
            boolean pinned = TYPE_IN.equalsIgnoreCase(deviceType) || TYPE_OUT.equalsIgnoreCase(deviceType);
            String direction = pinned
                    ? (TYPE_IN.equalsIgnoreCase(deviceType) ? IN : OUT)
                    : normalise(p.getPunchDirection());
            resolved.add(new Resolved(p.getPunchTime(), direction, pinned));
        }
        if (resolved.isEmpty()) {
            return PunchPair.empty();
        }
        resolved.sort(Comparator.comparing(Resolved::at));

        LocalDateTime firstIn = null;
        LocalDateTime lastOut = null;
        for (Resolved r : resolved) {
            if (IN.equals(r.direction())) {
                if (firstIn == null) {
                    firstIn = r.at();
                }
            } else {
                lastOut = r.at();
            }
        }
        if (firstIn != null && lastOut != null) {
            // Guard: if lastOut is not after firstIn the pair is inverted — the most common cause is
            // a night-shift employee with no roster whose morning OUT (e.g. 06:26) and evening IN
            // (e.g. 21:42) were both attributed to the same calendar day by the 06:00-boundary rule.
            // Duration.between(21:42, 06:26) = −916 minutes, which produces negative work hours,
            // ANOMALY status, and a negative contribution to the monthly total_work_hours.
            // Fix: when the pair is inverted, discard the OUT and return only the IN so that the
            // day is treated as a single-punch ANOMALY that HR can correct, rather than silently
            // storing a corrupted negative duration.
            if (!lastOut.isAfter(firstIn)) {
                log.warn("Inverted punch pair: firstIn={} is after lastOut={} — " +
                         "discarding OUT to prevent negative work hours. " +
                         "Employee likely has no shift roster; assign one to fix attribution.",
                         firstIn, lastOut);
                return new PunchPair(firstIn, null, false);
            }
            return new PunchPair(firstIn, lastOut, false);
        }

        // The day is missing a side. If the punches that were free to carry either direction all
        // agree, their direction carries no information and the ordering does: first tap in, last
        // tap out. A single unpaired punch cannot be split this way — in and out would coincide.
        List<Resolved> derivable = resolved.stream().filter(r -> !r.pinned()).toList();
        if (derivable.size() >= 2) {
            Set<String> distinct = new HashSet<>();
            derivable.forEach(r -> distinct.add(r.direction()));
            if (distinct.size() == 1) {
                LocalDateTime earliest = derivable.get(0).at();
                LocalDateTime latest   = derivable.get(derivable.size() - 1).at();
                LocalDateTime derivedIn  = firstIn != null ? firstIn : earliest;
                LocalDateTime derivedOut = lastOut != null ? lastOut : latest;
                if (derivedOut.isAfter(derivedIn)) {
                    log.debug("Derived punch pair from ordering: {} punches all recorded as {} — IN {} / OUT {}",
                            derivable.size(), distinct.iterator().next(), derivedIn, derivedOut);
                    return new PunchPair(derivedIn, derivedOut, true);
                }
            }
        }
        return new PunchPair(firstIn, lastOut, false);
    }

    /**
     * The configured type of the device a punch came from, or null when the punch names no device
     * or names one that is not registered.
     *
     * <p>A punch's {@code device_id} is free text written by whichever path recorded it, so every
     * identifier a device is known by is accepted: the eSSL serial with or without the {@code eSSL-}
     * prefix the sync agent adds, the numeric machine id, the primary key, the Android id and the
     * device username.
     */
    public String deviceTypeFor(String rawDeviceId) {
        if (rawDeviceId == null || rawDeviceId.isBlank()) {
            return null;
        }
        Map<String, String> byKey = typeByKey();
        String probe = rawDeviceId.trim().toUpperCase();
        String type = byKey.get(probe);
        if (type != null) {
            return type;
        }
        // "eSSL-A1B2C3" also has to match a device registered as plain "A1B2C3".
        int dash = probe.lastIndexOf('-');
        if (dash >= 0 && dash < probe.length() - 1) {
            return byKey.get(probe.substring(dash + 1));
        }
        return null;
    }

    /** Drops the device cache. Called after a device is added or its type changes. */
    public void invalidateCache() {
        cachedTypeByKey = null;
    }

    private Map<String, String> typeByKey() {
        Map<String, String> snapshot = cachedTypeByKey;
        if (snapshot != null && System.currentTimeMillis() - cachedAtMillis < CACHE_TTL_MILLIS) {
            return snapshot;
        }
        Map<String, String> built = new HashMap<>();
        for (AttendanceDevice d : deviceRepository.findAll()) {
            String type = d.getDeviceType();
            if (type == null) {
                continue;
            }
            put(built, d.getEsslSerial(), type);
            put(built, d.getEsslSerial() != null ? "ESSL-" + d.getEsslSerial() : null, type);
            put(built, d.getDeviceNo() != null ? String.valueOf(d.getDeviceNo()) : null, type);
            put(built, d.getDeviceId() != null ? String.valueOf(d.getDeviceId()) : null, type);
            put(built, d.getAndroidDeviceId(), type);
            put(built, d.getDeviceUsername(), type);
        }
        cachedTypeByKey = built;
        cachedAtMillis = System.currentTimeMillis();
        return built;
    }

    private static void put(Map<String, String> map, String key, String type) {
        if (key != null && !key.isBlank()) {
            map.put(key.trim().toUpperCase(), type);
        }
    }

    /**
     * Case-insensitive, and tolerant of the numeric codes eSSL firmware uses. Anything else is read
     * as an arrival, matching what the sync path has always done — the alternative is discarding a
     * punch the employee really made.
     */
    private static String normalise(String direction) {
        if (direction == null) {
            return IN;
        }
        String d = direction.trim();
        if (OUT.equalsIgnoreCase(d) || "1".equals(d)) {
            return OUT;
        }
        return IN;
    }

    private record Resolved(LocalDateTime at, String direction, boolean pinned) {}
}
