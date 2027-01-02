package com.jeevantech.payroll.service.attendance;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.jeevantech.payroll.exception.ValidationException;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Rules for the stints HR enters on a correction, and the form they are stored in. */
public final class AttendanceStints {

    private static final int MAX_STINT_MINS = 23 * 60;
    private static final ObjectMapper JSON = new ObjectMapper()
            .registerModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private AttendanceStints() {
    }

    /** The stints in time order, or a ValidationException saying what HR has to fix. */
    public static List<AttendanceStint> validated(List<AttendanceStint> stints, LocalDate attendDate) {
        List<AttendanceStint> ordered = new ArrayList<>(stints);
        ordered.sort(Comparator.comparing(AttendanceStints::startsAt, Comparator.nullsLast(Comparator.naturalOrder())));

        AttendanceStint previous = null;
        for (AttendanceStint s : ordered) {
            if (!s.counted()) continue;
            if (s.inTime() == null || s.outTime() == null) {
                throw new ValidationException("Every ticked stint needs a punch in and a punch out. "
                        + "Enter the missing time or untick the stint.");
            }
            if (minutes(s) <= 0) {
                throw new ValidationException("A stint's punch out must be after its punch in.");
            }
            if (minutes(s) > MAX_STINT_MINS) {
                throw new ValidationException("A stint cannot be longer than 23 hours. Please check the dates.");
            }
            LocalDate day = s.inTime().toLocalDate();
            if (day.isBefore(attendDate.minusDays(1)) || day.isAfter(attendDate.plusDays(1))) {
                throw new ValidationException("A stint must start within a day of the attendance date " + attendDate + ".");
            }
            if (previous != null && s.inTime().isBefore(previous.outTime())) {
                throw new ValidationException("Two ticked stints overlap. Please check their times.");
            }
            previous = s;
        }
        return ordered;
    }

    public static List<AttendanceStint> counted(List<AttendanceStint> stints) {
        return stints.stream().filter(AttendanceStint::counted).toList();
    }

    /** Minutes at work in the ticked stints, with the shift break taken off once. */
    public static long workedMinutes(List<AttendanceStint> stints, int breakMins) {
        long atWork = counted(stints).stream().mapToLong(AttendanceStints::minutes).sum();
        return Math.max(0, atWork - breakMins);
    }

    /** Whole minutes, as the screen shows the punches. */
    private static long minutes(AttendanceStint s) {
        return Duration.between(s.inTime().truncatedTo(ChronoUnit.MINUTES),
                s.outTime().truncatedTo(ChronoUnit.MINUTES)).toMinutes();
    }

    /**
     * The stints the punches show, or null when the day's recorded in and out are not theirs: HR
     * corrected the day to one in and one out, and the register has to show what HR approved.
     */
    static List<AttendanceStint> fromPunches(WorkSessions.Day day, LocalTime recordedIn, LocalTime recordedOut) {
        if (!sameTime(day.firstIn(), recordedIn) || !sameTime(day.lastOut(), recordedOut)) return null;
        return day.sessions().stream().map(s -> new AttendanceStint(s.in(), s.out(), true)).toList();
    }

    private static boolean sameTime(LocalDateTime punch, LocalTime recorded) {
        if (punch == null || recorded == null) return punch == null && recorded == null;
        return punch.toLocalTime().truncatedTo(ChronoUnit.SECONDS).equals(recorded.truncatedTo(ChronoUnit.SECONDS));
    }

    private static LocalDateTime startsAt(AttendanceStint s) {
        return s.inTime() != null ? s.inTime() : s.outTime();
    }

    public static String toJson(List<AttendanceStint> stints) {
        if (stints == null) return null;
        try {
            return JSON.writeValueAsString(stints);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not store the day's stints", e);
        }
    }

    /** Null when the day was not decided by stint. */
    public static List<AttendanceStint> fromJson(String json) {
        if (json == null || json.isBlank()) return null;
        try {
            return JSON.readValue(json, new TypeReference<List<AttendanceStint>>() { });
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not read the day's stints", e);
        }
    }
}
