package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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

        // THE READER DECIDES, NEVER THE PAYLOAD.
        //
        // The direction a terminal writes into its own record is not evidence. A registered reader
        // is physically sited as an entrance or an exit, and that siting is the fact; the field is
        // whatever the firmware happened to stamp. Production bears this out: across 1-22 September
        // the two-way readers "Made-Ups" and "Office" wrote IN on all 4,081 of their taps and OUT
        // on none, so the field carried no information whatsoever.
        //
        //   tagged IN          -> every tap is an arrival
        //   tagged OUT         -> every tap is a departure
        //   tagged IN_AND_OUT  -> the reader cannot tell us, so POSITION does: the day's earliest
        //                         such tap is the arrival, the latest is the departure
        //   no tag at all      -> treated as IN_AND_OUT, because an unregistered reader has told us
        //                         nothing either. Register it; until then position is the only
        //                         honest reading. On this data that is 1,288 taps a month.
        List<LocalDateTime> pinnedIn  = new ArrayList<>();
        List<LocalDateTime> pinnedOut = new ArrayList<>();
        List<LocalDateTime> free      = new ArrayList<>();

        for (EmpAttendRawPunch p : punches) {
            if (p.getPunchTime() == null) continue;
            String deviceType = deviceTypeFor(p.getDeviceId());
            if (TYPE_IN.equalsIgnoreCase(deviceType))       pinnedIn.add(p.getPunchTime());
            else if (TYPE_OUT.equalsIgnoreCase(deviceType)) pinnedOut.add(p.getPunchTime());
            else                                            free.add(p.getPunchTime());
        }
        return pair(pinnedIn, pinnedOut, free);
    }

    /**
     * The day's taps with the direction their reader gives them: {@link WorkSessions.Kind#IN} and
     * {@link WorkSessions.Kind#OUT} from readers tagged that way, {@link WorkSessions.Kind#FREE}
     * from two-way and unregistered readers. Same reading as {@link #resolvePair}.
     */
    public List<WorkSessions.Tap> tapsOf(List<EmpAttendRawPunch> punches) {
        List<WorkSessions.Tap> taps = new ArrayList<>();
        if (punches == null) return taps;
        for (EmpAttendRawPunch p : punches) {
            if (p.getPunchTime() == null) continue;
            String deviceType = deviceTypeFor(p.getDeviceId());
            WorkSessions.Kind kind = TYPE_IN.equalsIgnoreCase(deviceType) ? WorkSessions.Kind.IN
                    : TYPE_OUT.equalsIgnoreCase(deviceType) ? WorkSessions.Kind.OUT
                    : WorkSessions.Kind.FREE;
            taps.add(new WorkSessions.Tap(p.getPunchTime(), kind));
        }
        return taps;
    }

    /**
     * The pairing rules on taps already sorted into pinned-IN, pinned-OUT and free. Shared by the
     * whole-day pair and by each work session, so a day that is one session reads exactly as its
     * pair always has.
     */
    static PunchPair pair(List<LocalDateTime> pinnedIn, List<LocalDateTime> pinnedOut,
                          List<LocalDateTime> free) {
        pinnedIn = new ArrayList<>(pinnedIn);
        pinnedOut = new ArrayList<>(pinnedOut);
        free = new ArrayList<>(free);
        if (pinnedIn.isEmpty() && pinnedOut.isEmpty() && free.isEmpty()) {
            return PunchPair.empty();
        }
        Collections.sort(pinnedIn);
        Collections.sort(pinnedOut);
        Collections.sort(free);

        LocalDateTime firstIn = pinnedIn.isEmpty()  ? null : pinnedIn.get(0);
        LocalDateTime lastOut = pinnedOut.isEmpty() ? null : pinnedOut.get(pinnedOut.size() - 1);
        boolean derived = false;

        if (!free.isEmpty()) {
            LocalDateTime earliestFree = free.get(0);
            LocalDateTime latestFree   = free.get(free.size() - 1);

            if (firstIn == null && lastOut == null) {
                // Nothing pinned, so position is all there is.
                firstIn = earliestFree;
                derived = true;
                if (free.size() >= 2) {
                    lastOut = latestFree;
                }
                // ONE tap cannot be both halves of a day. Leaving the departure missing is the
                // point: the day becomes an anomaly somebody looks at, rather than a silently
                // complete day of zero hours.
            } else if (firstIn == null) {
                firstIn = earliestFree;
                derived = true;
            } else if (lastOut == null) {
                lastOut = latestFree;
                derived = true;
            } else {
                // Both halves already pinned. A free tap outside that envelope is still the
                // earliest arrival, or the latest departure, that the day has evidence for.
                if (earliestFree.isBefore(firstIn)) { firstIn = earliestFree; derived = true; }
                if (latestFree.isAfter(lastOut))    { lastOut = latestFree;   derived = true; }
            }
        }

        // An OUT that is not after its IN is not a day, it is a mis-attribution -- most often a
        // night-shift worker with no roster whose morning departure and evening arrival both landed
        // on one calendar day. Writing it through produces negative hours, a negative contribution
        // to the monthly total, and an anomaly nobody can read. Keep the arrival, drop the
        // departure, and let a human see it.
        if (firstIn != null && lastOut != null && !lastOut.isAfter(firstIn)) {
            log.warn("Inverted punch pair: IN {} is not before OUT {} -- keeping the arrival and "
                            + "discarding the departure to avoid negative work hours. The employee "
                            + "most likely has no shift roster.",
                    firstIn, lastOut);
            return new PunchPair(firstIn, null, derived);
        }

        if (derived) {
            log.debug("Punch pair from reader tags and ordering: IN {} / OUT {} "
                            + "({} pinned-in, {} pinned-out, {} untagged)",
                    firstIn, lastOut, pinnedIn.size(), pinnedOut.size(), free.size());
        }
        return new PunchPair(firstIn, lastOut, derived);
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

}
