package com.jeevantech.payroll.service.employee;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Who arrived for work on a given date, for the Work Management page.
 *
 * <h2>The problem</h2>
 *
 * <p>The page used to list everyone whose attendance day for the chosen date had a punch-in. That
 * trusts the date a punch was <i>filed under</i>, and for the morning crew that date is sometimes a
 * day early: an arrival before Shift-1's window opens can be claimed by the previous night's shift,
 * and from then on the worker's days are filed one date behind. Two things follow, both measured on
 * production in September:
 *
 * <ul>
 *   <li>On the morning itself the worker is missing from "Machine Assign": their arrival sits on
 *       yesterday's attendance day and today's does not exist yet. On 21–25 September that was
 *       50–96 people a morning.</li>
 *   <li>Looking back at a past date, the same worker appears on the wrong date, carrying the next
 *       morning's punch-in time.</li>
 * </ul>
 *
 * <h2>The rule</h2>
 *
 * <p>Each tap linked to an attendance day carries its full timestamp, so the date it happened on is
 * a fact. The page uses that fact only where it is unambiguous, and otherwise keeps what the system
 * filed, so every correctly filed day is shown exactly as before:
 *
 * <ol>
 *   <li><b>A daytime arrival belongs to the date it happened.</b> Daytime is
 *       {@value #DAYTIME_FROM_HOUR}:00 to {@value #DAYTIME_UNTIL_HOUR}:00. A 05:01 arrival on the
 *       22nd is shown on the 22nd whatever date it was filed under. This goes by the arrival's own
 *       time and not by the day's shift label: the misfiled days are exactly the ones that carry the
 *       wrong label, because the morning arrival was taken by the night shift and the day was
 *       labelled Shift-3 (employee 12606, 05:39 to 14:05 on the 17th, filed as a Shift-3 day on
 *       the 16th).</li>
 *   <li><b>A night-time arrival goes with its shift.</b> Within {@value #NIGHT_ARRIVAL_WINDOW_HOURS}
 *       hours of a start of the day's shift it is for that start's date: a night worker's 00:30 is
 *       for the night before, a Shift-1 worker's 01:54 for that morning. Further from any start it
 *       stays where it was filed.</li>
 *   <li><b>A stray morning tap counts too.</b> A morning tap is sometimes attached to a day whose
 *       recorded arrival is from another date (employee 10923, 05:37 on 22 September, sits in the
 *       21st's finished day; 13231's own 06:02 on the 15th sits in a day whose recorded arrival is
 *       the 16th's), and some taps are not linked to any day at all. Such a tap counts as an arrival
 *       on its own date when it falls before {@value #MORNING_UNTIL_HOUR}:00, the small hours
 *       included, and is at least {@value #NOT_A_DEPARTURE_HOURS} hours from the holding day's own
 *       arrival — the attendance engine never files a departure further than that from its
 *       arrival, so such a tap cannot be that day's punch-out. That is what keeps departures out:
 *       a night worker's 06:10 after a 21:45 arrival, a twelve-hour night worker's 06:09 after
 *       17:30, a late Shift-2 departure at 00:23 after 13:51 — all 8 to 13 hours. Nor may it close a
 *       night stint: a double shift's punch-out (10535, 22:31 in and 02:50 out after an 08:26
 *       arrival) is far from the day's first arrival but follows a night-time tap. A tap also counts
 *       when it comes at least {@value #AFTER_DEPARTURE_HOURS} hours after the holding day's own
 *       departure, which covers a quick return: 13074 left Shift-2 at 22:19 and was back at 05:25,
 *       under 16 hours from the 13:30 arrival but plainly a new arrival. It is not
 *       limited to the shift's own window, because on days measured before shift inference the
 *       shift is the roster's, and General-1 workers who clock in at 05:55 for Shift-1 hours would
 *       fall outside it. A tap linked to no day counts only for someone who has an attendance day
 *       on the date, as the page always required.</li>
 *   <li><b>A day filed under the date wins.</b> If the person's own attendance day for the date has
 *       its own arrival on that date, that is the one shown, exactly as before; the other sources
 *       only fill in for someone who would otherwise be missing. An arrival found on another date's
 *       day is shown with the shift of the person's own day for the date when there is one — the
 *       shift the page showed before — so the machine list offered is that shift's.</li>
 * </ol>
 *
 * <ol start="5">
 *   <li><b>Nobody who punched in is left out.</b> Someone none of the above found, with a tap on the
 *       date that is linked to no attendance day, is listed whatever the time, unless that tap is a punch-out. Reading the person's taps in
 *       order, a tap is a punch-out when it is on an OUT reader, is a day's recorded departure, or,
 *       on a two-way reader, comes under {@value #NOT_A_DEPARTURE_HOURS} hours after an arrival.</li>
 * </ol>
 *
 * <p>No direction message from the reader is read anywhere in this; only tap times and shifts.
 */
public final class WorkDayArrivals {

    static final int DAYTIME_FROM_HOUR = 4;   // before this is the small hours
    static final int DAYTIME_UNTIL_HOUR = 18;

    static final int MORNING_UNTIL_HOUR = 12;
    /** How far from its shift's start a night-time arrival may be and still be for that shift. */
    static final int NIGHT_ARRIVAL_WINDOW_HOURS = 5;
    /** The attendance engine's own limit on how far a departure may be from its arrival. */
    static final int NOT_A_DEPARTURE_HOURS = 16;
    /** How long after a day's own departure a morning tap is a fresh arrival, not a repeat tap. */
    static final int AFTER_DEPARTURE_HOURS = 3;
    /** Taps this close together are one tap made twice. */
    static final int REPEAT_TAP_MINS = 10;

    private WorkDayArrivals() {
    }

    /**
     * One attendance day and the taps linked to it. Taps not linked to any day come as a candidate
     * with a null {@code attendDate}.
     *
     * @param firstIn    the day's recorded arrival time, or null when it has none
     * @param shiftStart the start of the day's shift, or null when the day has no shift
     * @param linkedTaps the full timestamps of every tap linked to the day; when none of them is the
     *                   recorded arrival, the stored time on the attendance date is used instead
     * @param lastOut    the day's recorded departure time, or null when it has none
     * @param inReaderTaps  the linked taps made on a reader registered as IN
     * @param outReaderTaps the linked taps made on a reader registered as OUT
     */
    public record Candidate(String empNo, LocalDate attendDate, LocalTime firstIn,
                            Integer shiftId, String shiftName, LocalTime shiftStart,
                            List<LocalDateTime> linkedTaps, LocalTime lastOut,
                            java.util.Set<LocalDateTime> inReaderTaps,
                            java.util.Set<LocalDateTime> outReaderTaps) {

        /** A day whose readers are all two-way or unregistered. */
        public Candidate(String empNo, LocalDate attendDate, LocalTime firstIn, Integer shiftId,
                         String shiftName, LocalTime shiftStart, List<LocalDateTime> linkedTaps,
                         LocalTime lastOut) {
            this(empNo, attendDate, firstIn, shiftId, shiftName, shiftStart, linkedTaps, lastOut,
                    java.util.Set.of(), java.util.Set.of());
        }

        /** A day whose departure is not needed. */
        public Candidate(String empNo, LocalDate attendDate, LocalTime firstIn, Integer shiftId,
                         String shiftName, LocalTime shiftStart, List<LocalDateTime> linkedTaps) {
            this(empNo, attendDate, firstIn, shiftId, shiftName, shiftStart, linkedTaps, null);
        }
    }

    /** Someone who arrived for work on the date asked about. */
    public record Arrival(String empNo, LocalDateTime at, Integer shiftId, String shiftName) {
    }

    /**
     * Everyone who arrived for work on {@code date}, keyed by employee number. Pass the attendance
     * days from the day before to the day after, so an arrival filed a date early or late is found.
     */
    public static Map<String, Arrival> arrivedOn(LocalDate date, Collection<Candidate> candidates) {
        Map<String, Arrival> ownDay = new HashMap<>();
        Map<String, Arrival> elsewhere = new HashMap<>();

        for (Candidate c : candidates) {
            List<LocalDateTime> taps = c.linkedTaps() != null ? c.linkedTaps() : List.of();

            // Unlinked taps of someone with no day for the date are left to rule 5.
            if (c.attendDate() == null && !hasDayOn(c.empNo(), date, candidates)) continue;

            LocalDateTime recorded = recordedArrival(c, taps);
            LocalDateTime departed = recordedDeparture(c, taps);
            if (recorded != null && date.equals(dateOfRecordedArrival(c, recorded))) {
                keepEarliest(date.equals(c.attendDate()) ? ownDay : elsewhere,
                        new Arrival(c.empNo(), recorded, c.shiftId(), c.shiftName()));
            }

            for (LocalDateTime tap : taps) {
                if (tap != null && !tap.equals(recorded) && date.equals(tap.toLocalDate())
                        && isStrayArrival(c, tap, recorded, departed)) {
                    keepEarliest(date.equals(c.attendDate()) ? ownDay : elsewhere,
                            new Arrival(c.empNo(), tap, c.shiftId(), c.shiftName()));
                }
            }
        }

        Map<String, Arrival> arrived = new HashMap<>();
        elsewhere.forEach((emp, a) -> arrived.put(emp, withShiftOfOwnDay(a, date, candidates)));
        arrived.putAll(ownDay);   // rule 4: the day filed under the date wins
        addLooseArrivals(date, candidates, arrived);
        return arrived;
    }

    /** One tap with what is known about it, for rule 5. */
    private record Tap(LocalDateTime at, boolean in, boolean out, boolean loose) {
    }

    /** Rule 5: adds whoever punched in on the date but was not found by the rules before it. */
    private static void addLooseArrivals(LocalDate date, Collection<Candidate> candidates,
                                         Map<String, Arrival> arrived) {
        Map<String, List<Tap>> tapsOf = new HashMap<>();
        for (Candidate c : candidates) {
            if (arrived.containsKey(c.empNo()) || c.linkedTaps() == null) continue;
            boolean loose = c.attendDate() == null;
            LocalDateTime recorded = recordedArrival(c, c.linkedTaps());
            LocalDateTime departed = recordedDeparture(c, c.linkedTaps());
            for (LocalDateTime t : c.linkedTaps()) {
                if (t == null) continue;
                tapsOf.computeIfAbsent(c.empNo(), k -> new ArrayList<>()).add(new Tap(t,
                        t.equals(recorded) || c.inReaderTaps().contains(t),
                        t.equals(departed) || c.outReaderTaps().contains(t),
                        loose));
            }
        }

        tapsOf.forEach((emp, taps) -> {
            taps.sort(Comparator.comparing(Tap::at));
            LocalDateTime previous = null;
            boolean atWork = false;
            for (Tap tap : taps) {
                if (previous != null && Duration.between(previous, tap.at()).toMinutes() < REPEAT_TAP_MINS) continue;
                boolean departure = tap.out() || (!tap.in() && atWork
                        && Duration.between(previous, tap.at()).toHours() < NOT_A_DEPARTURE_HOURS);
                if (!departure && tap.loose() && date.equals(tap.at().toLocalDate())) {
                    Arrival a = new Arrival(emp, tap.at(), null, null);
                    arrived.put(emp, withShiftOfOwnDay(a, date, candidates));
                    break;
                }
                atWork = !departure;
                previous = tap.at();
            }
        });
    }

    /**
     * Rules 1 and 2: the date a day's recorded arrival is shown on. A daytime arrival is on its own
     * date. A night-time one is for the nearest start of the day's shift when it is within
     * {@value #NIGHT_ARRIVAL_WINDOW_HOURS} hours of it — 12654 came in at 01:54 on the 26th for the
     * 06:00 shift and left at 14:10 — and otherwise stays where it was filed, because an evening tap
     * far from any start of its day's shift (11512, 21:37 on a Shift-1 day) says nothing about which
     * date it was for.
     */
    static LocalDate dateOfRecordedArrival(Candidate c, LocalDateTime recorded) {
        if (isDaytime(recorded)) return recorded.toLocalDate();
        if (c.shiftStart() != null) {
            for (int offset = -1; offset <= 1; offset++) {
                LocalDateTime start = recorded.toLocalDate().plusDays(offset).atTime(c.shiftStart());
                if (Math.abs(Duration.between(start, recorded).toMinutes()) <= NIGHT_ARRIVAL_WINDOW_HOURS * 60L) {
                    return start.toLocalDate();
                }
            }
        }
        return c.attendDate();
    }

    /**
     * Rule 3: a tap before noon that cannot be the holding day's departure — too far from its
     * arrival, or well after its departure. A tap linked to no day stands on its own.
     */
    static boolean isStrayArrival(Candidate c, LocalDateTime tap, LocalDateTime recorded,
                                  LocalDateTime departed) {
        if (tap.getHour() >= MORNING_UNTIL_HOUR) return false;
        // The reader decides first, as everywhere else: a tap on an OUT reader is a punch-out, and a
        // tap on an IN reader cannot be closing a stint. Only two-way and unregistered readers
        // leave it to timing.
        if (c.outReaderTaps().contains(tap)) return false;
        if (c.attendDate() == null) return tap.getHour() >= DAYTIME_FROM_HOUR;
        if (recorded == null) return false;
        if (!c.inReaderTaps().contains(tap) && closesAStint(c, tap, departed)) return false;
        if (Math.abs(Duration.between(recorded, tap).toHours()) >= NOT_A_DEPARTURE_HOURS) return true;
        return departed != null && departed.isAfter(recorded)
                && Duration.between(departed, tap).toMinutes() >= AFTER_DEPARTURE_HOURS * 60L;
    }

    /**
     * Whether this morning tap ends a night stint rather than starting a day: the tap before it on
     * the same day was at night ({@value #DAYTIME_UNTIL_HOUR}:00 to {@value #DAYTIME_FROM_HOUR}:00),
     * under {@value #NOT_A_DEPARTURE_HOURS} hours earlier, and is not the day's own departure. A
     * double shift's punch-out can be 16 hours or more after the day's first arrival — 10535 worked
     * 08:26-17:37 and 22:31-02:50 — but it follows a night arrival. A real morning arrival follows a
     * punch-out or a daytime tap: the misfiled days hold the previous afternoon's 14:00 departure
     * right before the next morning's arrival.
     */
    private static boolean closesAStint(Candidate c, LocalDateTime tap, LocalDateTime departed) {
        // The tap before this one, skipping repeats of it a few minutes earlier: 05:22:29 then
        // 05:22:31 is one tap, and the earlier of the two must not make the later look like a start.
        LocalDateTime notBefore = tap.minusMinutes(REPEAT_TAP_MINS);
        LocalDateTime previous = null;
        for (LocalDateTime t : c.linkedTaps()) {
            if (t != null && t.isBefore(notBefore) && (previous == null || t.isAfter(previous))) previous = t;
        }
        if (previous == null || previous.equals(departed) || isDaytime(previous)) return false;
        return Duration.between(previous, tap).toHours() < NOT_A_DEPARTURE_HOURS;
    }

    /** The linked tap the day recorded as its departure, the latest match, or null. */
    private static LocalDateTime recordedDeparture(Candidate c, List<LocalDateTime> taps) {
        if (c.lastOut() == null) return null;
        LocalTime recorded = c.lastOut().truncatedTo(ChronoUnit.SECONDS);
        LocalDateTime match = null;
        for (LocalDateTime tap : taps) {
            if (tap == null || !tap.toLocalTime().truncatedTo(ChronoUnit.SECONDS).equals(recorded)) continue;
            if (match == null || tap.isAfter(match)) match = tap;
        }
        return match;
    }

    private static boolean hasDayOn(String empNo, LocalDate date, Collection<Candidate> candidates) {
        for (Candidate c : candidates) {
            if (c.empNo().equals(empNo) && date.equals(c.attendDate())) return true;
        }
        return false;
    }

    /** An arrival found away from its own date takes the shift of the person's day for that date. */
    private static Arrival withShiftOfOwnDay(Arrival a, LocalDate date, Collection<Candidate> candidates) {
        for (Candidate c : candidates) {
            if (c.empNo().equals(a.empNo()) && date.equals(c.attendDate()) && c.shiftId() != null) {
                return new Arrival(a.empNo(), a.at(), c.shiftId(), c.shiftName());
            }
        }
        return a;
    }

    /**
     * The tap the day recorded as its arrival, compared to the second. Should the same time of day
     * appear on two dates (13176 tapped at 05:47:14 on both the 21st and the 22nd), the one on the
     * day's own date wins, otherwise the later. Without a matching tap, the stored time on the
     * attendance date — what the page showed before.
     */
    private static LocalDateTime recordedArrival(Candidate c, List<LocalDateTime> taps) {
        if (c.firstIn() == null) return null;
        LocalTime recorded = c.firstIn().truncatedTo(ChronoUnit.SECONDS);
        LocalDateTime match = null;
        for (LocalDateTime tap : taps) {
            if (tap == null || !tap.toLocalTime().truncatedTo(ChronoUnit.SECONDS).equals(recorded)) continue;
            if (tap.toLocalDate().equals(c.attendDate())) return tap;
            if (match == null || tap.isAfter(match)) match = tap;
        }
        if (match != null) return match;
        return c.attendDate() != null ? c.attendDate().atTime(c.firstIn()) : null;
    }

    private static boolean isDaytime(LocalDateTime t) {
        return isDaytime(t.toLocalTime());
    }

    private static boolean isDaytime(LocalTime t) {
        return t.getHour() >= DAYTIME_FROM_HOUR && t.getHour() < DAYTIME_UNTIL_HOUR;
    }

    private static void keepEarliest(Map<String, Arrival> into, Arrival a) {
        into.merge(a.empNo(), a, (kept, other) -> other.at().isBefore(kept.at()) ? other : kept);
    }
}
