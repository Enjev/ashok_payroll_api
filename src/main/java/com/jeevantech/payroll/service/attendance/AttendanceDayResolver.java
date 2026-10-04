package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
import com.jeevantech.payroll.entity.tams.EmpShiftRoster;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Decides which attendance date a punch belongs to.
 *
 * <p>A calendar date is the wrong unit for a workforce on mixed shifts: a night crew rostered
 * 22:00–06:00 taps out the following morning, and both taps belong to the day the shift started.
 * Two rules resolve this, in order.
 *
 * <ol>
 *   <li><b>An open shift window claims the punch.</b> For each candidate date, the window runs
 *       from {@code start − earlyInMins} to {@code end + lateOutMins}. Employee-specific rosters and
 *       active daily summaries take priority; un-rostered workers evaluate all active company shifts.
 *       So a rostered or un-rostered early arrival (e.g. 05:30 for a 06:00 shift) and a departure
 *       pushed out by overtime both land on the shift's own day.</li>
 *   <li><b>Otherwise the attendance day runs 06:00 to 06:00.</b> Punches no shift window claims —
 *       employees with no roster and taps well outside any shift window — are attributed to the
 *       06:00-based day, so a 02:00 tap belongs to the previous day rather than starting a new one
 *       at midnight.</li>
 * </ol>
 *
 * <p>When two windows overlap, an OUT closes the earlier shift and an IN opens the nearer one.
 */
@Slf4j
@Service
public class AttendanceDayResolver {

    /**
     * Start of the attendance day. 06:00 sits in the gap every shift pattern leaves: after the night
     * crew has gone and before the morning crew arrives, so no shift is ever cut in half by it.
     */
    public static final LocalTime DAY_BOUNDARY = LocalTime.of(6, 0);

    /** Defaults applied when a shift leaves its tolerance windows unset. */
    static final int DEFAULT_EARLY_IN_MINS = 120;
    static final int DEFAULT_LATE_OUT_MINS = 360;

    private final EmpShiftRosterRepository rosterRepository;
    private final EmpAttendDailySummaryRepository dailySummaryRepository;
    private final MasterShiftRepository shiftRepository;

    /**
     * Cached view of the active shifts. Optional: null in unit tests, which pass the repository
     * directly. Worth having because the all-shifts fallback now runs for rostered employees too,
     * so an uncached read would be three lookups per punch on every batch.
     */
    private final ActiveShiftProvider activeShiftProvider;

    @org.springframework.beans.factory.annotation.Autowired
    public AttendanceDayResolver(EmpShiftRosterRepository rosterRepository,
                                 EmpAttendDailySummaryRepository dailySummaryRepository,
                                 MasterShiftRepository shiftRepository,
                                 ActiveShiftProvider activeShiftProvider) {
        this.rosterRepository = rosterRepository;
        this.dailySummaryRepository = dailySummaryRepository;
        this.shiftRepository = shiftRepository;
        this.activeShiftProvider = activeShiftProvider;
    }

    public AttendanceDayResolver(EmpShiftRosterRepository rosterRepository,
                                 EmpAttendDailySummaryRepository dailySummaryRepository,
                                 MasterShiftRepository shiftRepository) {
        this(rosterRepository, dailySummaryRepository, shiftRepository, null);
    }

    public AttendanceDayResolver(EmpShiftRosterRepository rosterRepository,
                                 EmpAttendDailySummaryRepository dailySummaryRepository) {
        this(rosterRepository, dailySummaryRepository, null, null);
    }

    /**
     * The attendance day a timestamp falls in on the 06:00–06:00 rule alone, ignoring shifts.
     * Exposed for callers that need the boundary without a roster lookup, and for tests.
     */
    public static LocalDate calendarDayOf(LocalDateTime punchTime) {
        return punchTime.minusHours(DAY_BOUNDARY.getHour())
                        .minusMinutes(DAY_BOUNDARY.getMinute())
                        .toLocalDate();
    }

    /**
     * @param direction the punch's direction <em>after</em> device resolution, so that an IN reader
     *                  reporting OUT does not flip the tie-break
     */
    public LocalDate resolve(String empNo, LocalDateTime punchTime, String direction) {
        LocalDate boundaryDay = calendarDayOf(punchTime);

        // Three dates can own the punch, and all three are needed.
        //   boundaryDay - 1 : a night shift whose late-out tail reaches into this day
        //   boundaryDay     : the ordinary case
        //   boundaryDay + 1 : an early arrival before 06:00 for a shift starting at or after it —
        //                     the boundary puts a 04:30 tap on the previous day, but the morning
        //                     crew's early-in window is what actually claims it
        List<Claim> claims = claimsOn(empNo, punchTime,
                List.of(boundaryDay.minusDays(1), boundaryDay, boundaryDay.plusDays(1)));

        // Only when nothing claimed it is a further lookup worth paying for: a shift configured with
        // more than a day of late-out tolerance can reach back further still.
        if (claims.isEmpty()) {
            claims = claimsOn(empNo, punchTime, List.of(boundaryDay.minusDays(2)));
        }

        if (claims.isEmpty()) {
            return boundaryDay;
        }
        if (claims.size() == 1) {
            return claims.get(0).date();
        }

        if (PunchDirectionResolver.OUT.equals(direction)) {
            // Earliest first: a departure closes the oldest shift still standing open.
            Claim earliest = claims.get(0);
            log.debug("Punch at {} for emp={} claimed by {} overlapping shift windows; OUT closes {}",
                    punchTime, empNo, claims.size(), earliest.date());
            return earliest.date();
        }

        Claim nearest = claims.stream()
                .min((a, b) -> Long.compare(distanceToStart(a, punchTime), distanceToStart(b, punchTime)))
                .orElse(claims.get(0));
        log.debug("Punch at {} for emp={} claimed by {} overlapping shift windows; IN opens {}",
                punchTime, empNo, claims.size(), nearest.date());
        return nearest.date();
    }

    /**
     * Which of the candidate dates are willing to accept this punch.
     *
     * <p>Three rules are tried per date, in order, and the FIRST that accepts wins for that date:
     *
     * <ol>
     *   <li>{@link #assignedShiftClaim} — the shift the employee is assigned for that date.</li>
     *   <li>{@link #openSummaryClaim} — a day with no shift at all but an arrival still waiting
     *       for its departure.</li>
     *   <li>{@link #anyActiveShiftClaim} — any active shift whose window fits. This is what makes
     *       a 05:36 arrival land correctly for somebody rostered to the afternoon shift.</li>
     * </ol>
     *
     * <p>Dates arrive oldest-first, so the returned claims stay in date order — which
     * {@link #resolve} relies on when a departure has to close the oldest open shift.
     */
    private List<Claim> claimsOn(String empNo, LocalDateTime punchTime, List<LocalDate> dates) {
        List<Claim> claims = new ArrayList<>(dates.size());
        for (LocalDate date : dates) {
            MasterShift assigned = assignedShiftOn(empNo, date);
            EmpAttendDailySummary summary = dailySummaryRepository
                    .findByEmployeeEmpNoAndAttendDate(empNo, date).orElse(null);

            Claim claim = assignedShiftClaim(date, punchTime, assigned, summary);
            if (claim == null && !hasUsableTimes(assigned)) {
                claim = openSummaryClaim(date, punchTime, summary);
            }
            if (claim != null) {
                claims.add(claim);
            } else {
                claims.addAll(anyActiveShiftClaim(date, punchTime));
            }
        }
        return claims;
    }

    /** The shift this employee is assigned for that date: the roster, else the day's own record. */
    private MasterShift assignedShiftOn(String empNo, LocalDate date) {
        MasterShift rostered = rosterRepository.findCurrentRosterByEmployee(empNo, date)
                .map(EmpShiftRoster::getShift).orElse(null);
        if (rostered != null) return rostered;
        return dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(empNo, date)
                .map(EmpAttendDailySummary::getShift).orElse(null);
    }

    private static boolean hasUsableTimes(MasterShift shift) {
        return shift != null && shift.getStartTime() != null && shift.getEndTime() != null;
    }

    /** Rule 1: the assigned shift's own window, widened if the day is still waiting for an OUT. */
    private Claim assignedShiftClaim(LocalDate date, LocalDateTime punchTime,
                                     MasterShift assigned, EmpAttendDailySummary summary) {
        if (!hasUsableTimes(assigned)) return null;

        LocalDateTime coreStart = date.atTime(assigned.getStartTime());
        LocalDateTime coreEnd   = coreEnd(date, assigned);
        LocalDateTime opens     = coreStart.minusMinutes(earlyInMinsOf(assigned));
        LocalDateTime closes    = coreEnd.plusMinutes(lateOutMinsOf(assigned));

        LocalDateTime reached = reachForMissingDeparture(date, summary, opens);
        if (reached != null && reached.isAfter(closes)) closes = reached;

        return accepts(punchTime, opens, closes) ? new Claim(date, coreStart, coreEnd) : null;
    }

    /**
     * How far a day still missing its departure may reach forward to collect one, or null when it
     * may not reach at all. Sixteen hours from the arrival, so overtime an hour or two past the
     * shift end still belongs to the shift that earned it.
     *
     * <p>TWO CONDITIONS, both learned from production. Between 1 and 22 September the earlier
     * version of this reach mis-filed 3,364 OUT punches and 756 IN punches onto the previous day,
     * producing roughly 900 "missing punch-out" corrections a month:
     *
     * <ol>
     *   <li><b>Only while the pair is open.</b> A day that already has a departure has nothing to
     *       wait for and must stop claiming. Without this, every completed day kept a sixteen-hour
     *       net cast over the following afternoon.</li>
     *   <li><b>The pivot is this shift's window, not 06:00.</b> The old test asked whether the
     *       stored arrival was before {@link #DAY_BOUNDARY} and, if so, assumed it belonged to the
     *       next morning — true for a night shift, false for the day crew. Shift-1 opens at 05:15
     *       and its crew clock in from 05:30, so treating those as "tomorrow" pushed the reach to
     *       about 21:30 the NEXT day and the day swallowed its successor's departure.</li>
     * </ol>
     */
    private static LocalDateTime reachForMissingDeparture(LocalDate date,
                                                          EmpAttendDailySummary summary,
                                                          LocalDateTime windowOpens) {
        if (summary == null || summary.getFirstInTime() == null
                || summary.getLastOutTime() != null) {
            return null;
        }
        return arrivalOf(date, summary, windowOpens).plusHours(16);
    }

    /**
     * When this day's first arrival actually happened.
     *
     * <p>{@code first_in_time} is stored as a time of day with no date, so on its own it cannot say
     * whether 05:36 means this morning or tomorrow morning. The code used to GUESS, by comparing it
     * with the assigned shift's opening: earlier than the opening meant "tomorrow". That is right
     * for a night shift whose 02:00 arrival belongs to the night before, and wrong for anybody
     * working a different shift from their roster. A worker rostered to the afternoon shift
     * (opening 13:15) who clocks in at 05:36 and forgets to clock out was read as arriving at 05:36
     * the NEXT day — which stretched the day's reach to 21:36 tomorrow and let it take tomorrow's
     * departure, leaving a 32-hour day behind and a missing punch-out after it.
     *
     * <p>There is no need to guess. The punches already linked to this day carry their full
     * timestamps, and one of them is the tap the day recorded as its arrival — the one whose time
     * of day is {@code first_in_time}. That tap's date is the fact. It is not simply the earliest
     * linked tap: a day can hold an orphan departure from before its arrival (production has them
     * wherever days were filed a date early), and measuring the reach from that departure ends it
     * hours too soon. The guess survives only as a fallback, for a summary whose punches are not to
     * hand or do not include the recorded arrival.
     */
    private static LocalDateTime arrivalOf(LocalDate date, EmpAttendDailySummary summary,
                                           LocalDateTime pivot) {
        LocalDateTime actual = recordedArrivalTap(summary);
        if (actual != null) return actual;

        LocalDateTime guessed = date.atTime(summary.getFirstInTime());
        return guessed.isBefore(pivot) ? guessed.plusDays(1) : guessed;
    }

    /**
     * The linked tap the day recorded as its arrival, or null if it is not to hand. Compared to the
     * second, because that is what the reader records. Should the same time of day appear on two
     * dates, the later one wins: the day is open, so it is the arrival still waiting for its pair.
     */
    private static LocalDateTime recordedArrivalTap(EmpAttendDailySummary summary) {
        try {
            List<EmpAttendRawPunch> punches = summary.getPunches();
            if (punches == null || punches.isEmpty()) return null;
            LocalTime recorded = summary.getFirstInTime().truncatedTo(ChronoUnit.SECONDS);
            LocalDateTime arrival = null;
            for (EmpAttendRawPunch p : punches) {
                LocalDateTime t = p.getPunchTime();
                if (t == null || !t.toLocalTime().truncatedTo(ChronoUnit.SECONDS).equals(recorded)) continue;
                if (arrival == null || t.isAfter(arrival)) arrival = t;
            }
            return arrival;
        } catch (RuntimeException ex) {
            // A detached summary cannot load its punches. Fall back to the estimate rather than
            // fail the whole punch.
            return null;
        }
    }

    /**
     * Rule 2: a day with no shift at all — a week-off or holiday somebody worked — that has an
     * arrival and no departure yet. There is no window to pivot on here, so the 06:00 attendance
     * day remains the governing rule.
     */
    private static Claim openSummaryClaim(LocalDate date, LocalDateTime punchTime,
                                          EmpAttendDailySummary summary) {
        if (summary == null || summary.getFirstInTime() == null
                || summary.getLastOutTime() != null) {
            return null;
        }
        // Same fact-over-guess rule as the rostered path, with the 06:00 boundary as the fallback
        // pivot because a day with no shift has no window of its own.
        LocalDateTime firstIn = arrivalOf(date, summary, date.atTime(DAY_BOUNDARY));
        LocalDateTime maxOut = firstIn.plusHours(16);
        return accepts(punchTime, firstIn, maxOut) ? new Claim(date, firstIn, maxOut) : null;
    }

    /**
     * Rule 3: every active shift whose window fits, regardless of what the employee was assigned.
     *
     * <p>This is the rule that stops the roster corrupting attendance. The mill moves workers
     * between shifts to hold a minimum crew and the roster does not follow them, so an employee
     * rostered to the afternoon shift who clocks in at 05:36 has no assigned window that will take
     * the punch. Without this it falls to the 06:00 rule and is filed against the PREVIOUS day,
     * leaving the real day with a departure and no arrival.
     */
    private List<Claim> anyActiveShiftClaim(LocalDate date, LocalDateTime punchTime) {
        List<Claim> found = new ArrayList<>(2);
        for (MasterShift s : activeShifts()) {
            if (!hasUsableTimes(s)) continue;
            LocalDateTime coreStart = date.atTime(s.getStartTime());
            LocalDateTime coreEnd   = coreEnd(date, s);
            if (accepts(punchTime, coreStart.minusMinutes(earlyInMinsOf(s)),
                        coreEnd.plusMinutes(lateOutMinsOf(s)))) {
                found.add(new Claim(date, coreStart, coreEnd));
            }
        }
        return found;
    }

    /** Every active shift, from the cache when one is wired, else straight from the repository. */
    private List<MasterShift> activeShifts() {
        if (activeShiftProvider != null) return activeShiftProvider.activeShifts();
        if (shiftRepository == null) return List.of();
        List<MasterShift> all = shiftRepository.findByIsActiveTrue();
        return all != null ? all : List.of();
    }

    private static boolean accepts(LocalDateTime at, LocalDateTime opens, LocalDateTime closes) {
        return !at.isBefore(opens) && !at.isAfter(closes);
    }

    /**
     * A shift's end as an instant. {@code isNextDay} says it crosses midnight; an end that is not
     * after the start says the same thing for older rows where the flag was never set.
     */
    static LocalDateTime coreEnd(LocalDate date, MasterShift shift) {
        LocalDateTime start = date.atTime(shift.getStartTime());
        LocalDateTime end   = date.atTime(shift.getEndTime());
        if (Boolean.TRUE.equals(shift.getIsNextDay()) || !end.isAfter(start)) {
            end = end.plusDays(1);
        }
        return end;
    }

    static int earlyInMinsOf(MasterShift shift) {
        return shift != null && shift.getEarlyInMins() != null ? shift.getEarlyInMins() : DEFAULT_EARLY_IN_MINS;
    }

    static int lateOutMinsOf(MasterShift shift) {
        return shift != null && shift.getLateOutMins() != null ? shift.getLateOutMins() : DEFAULT_LATE_OUT_MINS;
    }

    private static long distanceToStart(Claim claim, LocalDateTime punchTime) {
        return Math.abs(Duration.between(claim.coreStart(), punchTime).toMinutes());
    }

    private record Claim(LocalDate date, LocalDateTime coreStart, LocalDateTime coreEnd) {}
}
