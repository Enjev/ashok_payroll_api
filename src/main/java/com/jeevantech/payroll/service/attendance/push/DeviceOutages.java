package com.jeevantech.payroll.service.attendance.push;

import com.jeevantech.payroll.dto.response.tams.DeviceConnectivityResponse;
import com.jeevantech.payroll.dto.response.tams.DeviceConnectivityResponse.Outage;
import com.jeevantech.payroll.entity.tams.AttendanceDeviceLog;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pairs a machine's WENT_OFFLINE and CAME_ONLINE events into outages. */
final class DeviceOutages {

    static final String WENT_OFFLINE = "WENT_OFFLINE";
    static final String CAME_ONLINE = "CAME_ONLINE";

    private static final Pattern LAST_SEEN = Pattern.compile("\"lastSeen\"\\s*:\\s*\"([^\"]+)\"");

    private DeviceOutages() {
    }

    /**
     * @param oldestFirst the two event types for one machine, oldest first
     * @param offlineNow  whether the machine is currently flagged offline
     */
    static DeviceConnectivityResponse build(List<AttendanceDeviceLog> oldestFirst, boolean offlineNow,
                                            int days, LocalDateTime now) {
        LocalDateTime since = now.minusDays(days);
        List<Outage> outages = new ArrayList<>();
        LocalDateTime open = null;
        for (AttendanceDeviceLog event : oldestFirst) {
            if (WENT_OFFLINE.equals(event.getEventType())) {
                if (open != null) {
                    // Gone quiet twice with no return between: the machine was re-approved meanwhile.
                    outages.add(new Outage(open, null, null, false));
                }
                open = lastSeen(event);
            } else if (CAME_ONLINE.equals(event.getEventType()) && open != null) {
                outages.add(new Outage(open, event.getCreatedDateTime(),
                        minutes(open, event.getCreatedDateTime()), false));
                open = null;
            }
        }
        if (open != null) {
            outages.add(offlineNow
                    ? new Outage(open, null, minutes(open, now), true)
                    : new Outage(open, null, null, false));
        }
        outages.removeIf(o -> !o.isOngoing()
                && (o.getCameOnline() != null ? o.getCameOnline() : o.getWentOffline()).isBefore(since));
        Collections.reverse(outages);

        // Only the part of each outage that falls inside the period counts towards the total.
        long total = outages.stream()
                .filter(o -> o.getMinutes() != null)
                .mapToLong(o -> minutes(o.getWentOffline().isBefore(since) ? since : o.getWentOffline(),
                        o.getCameOnline() != null ? o.getCameOnline() : now))
                .sum();
        return DeviceConnectivityResponse.builder()
                .days(days).offlineNow(offlineNow).outageCount(outages.size())
                .offlineMinutes(total).outages(outages).build();
    }

    private static long minutes(LocalDateTime from, LocalDateTime to) {
        return Math.max(0, Duration.between(from, to).toMinutes());
    }

    /** The outage starts at the last call, not at the later moment the check noticed it. */
    private static LocalDateTime lastSeen(AttendanceDeviceLog event) {
        Matcher m = event.getEventData() == null ? null : LAST_SEEN.matcher(event.getEventData());
        if (m != null && m.find()) {
            try {
                return ZonedDateTime.parse(m.group(1)).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
            } catch (DateTimeParseException ignored) {
                // fall through to the time of the event
            }
        }
        return event.getCreatedDateTime();
    }
}
