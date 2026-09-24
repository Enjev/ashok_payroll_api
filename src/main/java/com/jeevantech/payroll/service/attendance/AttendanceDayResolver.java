package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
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

    @org.springframework.beans.factory.annotation.Autowired
    public AttendanceDayResolver(EmpShiftRosterRepository rosterRepository,
                                 EmpAttendDailySummaryRepository dailySummaryRepository,
                                 MasterShiftRepository shiftRepository) {
        this.rosterRepository = rosterRepository;
        this.dailySummaryRepository = dailySummaryRepository;
        this.shiftRepository = shiftRepository;
    }

    public AttendanceDayResolver(EmpShiftRosterRepository rosterRepository,
                                 EmpAttendDailySummaryRepository dailySummaryRepository) {
        this(rosterRepository, dailySummaryRepository, null);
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

    private List<Claim> claimsOn(String empNo, LocalDateTime punchTime, List<LocalDate> dates) {
        List<Claim> claims = new ArrayList<>(dates.size());
        for (LocalDate date : dates) {
            MasterShift shift = null;
            Optional<EmpShiftRoster> roster = rosterRepository.findCurrentRosterByEmployee(empNo, date);
            Optional<EmpAttendDailySummary> summary = dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(empNo, date);
            if (roster.isPresent() && roster.get().getShift() != null) {
                shift = roster.get().getShift();
            } else {
                if (summary.isPresent() && summary.get().getShift() != null) {
                    shift = summary.get().getShift();
                }
            }

            boolean claimedByRoster = false;
            boolean hasValidShift = (shift != null && shift.getStartTime() != null && shift.getEndTime() != null);
            if (hasValidShift) {
                LocalDateTime coreStart = date.atTime(shift.getStartTime());
                LocalDateTime coreEnd   = coreEnd(date, shift);
                LocalDateTime windowStart = coreStart.minusMinutes(earlyInMinsOf(shift));
                LocalDateTime windowEnd   = coreEnd.plusMinutes(lateOutMinsOf(shift));

                // A day that is still waiting for its OUT may reach forward up to 16 hours to
                // collect one, so overtime an hour or two past the shift end still belongs to the
                // shift that earned it.
                //
                // TWO CONDITIONS, both learned from production. Between 1 and 22 September this
                // block mis-filed 3,364 OUT punches and 756 IN punches onto the previous day,
                // which is what produced ~900 "missing punch-out" corrections a month:
                //
                //  1. ONLY WHILE THE PAIR IS OPEN. A day that already has a departure has nothing
                //     to wait for, so it must stop claiming. Without this, every completed day
                //     kept a 16-hour net cast over the following afternoon.
                //
                //  2. THE PIVOT IS THIS SHIFT'S WINDOW, NOT 06:00. The old test asked whether the
                //     stored IN was before DAY_BOUNDARY and, if so, assumed it belonged to the
                //     next calendar morning — true for a night shift, false for the day crew.
                //     Shift-1 starts at 06:00 with early_in_mins = 45, so its window opens at
                //     05:15 and the crew clock in from 05:30. Treating those as "tomorrow" pushed
                //     maxOut to roughly 21:30 the NEXT day, so day D swallowed day D+1's OUT --
                //     and resolve() gives an OUT to the earliest claiming day.
                //
                //     Comparing against windowStart instead keeps both cases right: a 05:30 IN is
                //     not before Shift-1's 05:15 opening, so it stays on its own day; a 02:00 IN
                //     IS before Shift-3's 21:15 opening, so it is still correctly read as the
                //     morning after the night shift began.
                if (summary != null && summary.isPresent()
                        && summary.get().getFirstInTime() != null
                        && summary.get().getLastOutTime() == null) {
                    LocalDateTime firstIn = date.atTime(summary.get().getFirstInTime());
                    if (firstIn.isBefore(windowStart)) {
                        firstIn = firstIn.plusDays(1);
                    }
                    LocalDateTime maxOut = firstIn.plusHours(16);
                    if (maxOut.isAfter(windowEnd)) {
                        windowEnd = maxOut;
                    }
                }

                if (!punchTime.isBefore(windowStart) && !punchTime.isAfter(windowEnd)) {
                    claims.add(new Claim(date, coreStart, coreEnd));
                    claimedByRoster = true;
                }
            }
            
            if (!claimedByRoster) {
                // Edge Case Fallback 1: If an existing summary has an IN punch (e.g. Week Off OT, Holiday OT),
                // allow up to 16 hours to punch OUT.
                // Same open-pair condition as above. There is no shift here, so there is no
                // window to pivot on and the 06:00 attendance day remains the governing rule.
                boolean claimedByFallback1 = false;
                if (!hasValidShift
                        && summary != null && summary.isPresent()
                        && summary.get().getFirstInTime() != null
                        && summary.get().getLastOutTime() == null) {
                    LocalDateTime firstIn = date.atTime(summary.get().getFirstInTime());
                    if (summary.get().getFirstInTime().isBefore(DAY_BOUNDARY)) {
                        firstIn = firstIn.plusDays(1);
                    }
                    LocalDateTime maxOut = firstIn.plusHours(16);
                    if (!punchTime.isBefore(firstIn) && !punchTime.isAfter(maxOut)) {
                        claims.add(new Claim(date, firstIn, maxOut));
                        claimedByFallback1 = true;
                    }
                }

                // Edge Case Fallback 2: Evaluate all active company shifts.
                // This ensures early morning arrivals for un-rostered employees OR employees rostered for a different shift
                // (e.g. 05:30 AM arrival for Shift 1, but rostered for Shift 4) are safely claimed by the correct shift.
                if (!claimedByFallback1 && shiftRepository != null) {
                    List<MasterShift> activeShifts = shiftRepository.findByIsActiveTrue();
                    for (MasterShift s : activeShifts) {
                        if (s.getStartTime() == null || s.getEndTime() == null) continue;
                        LocalDateTime coreStart = date.atTime(s.getStartTime());
                        LocalDateTime coreEnd   = coreEnd(date, s);
                        LocalDateTime windowStart = coreStart.minusMinutes(earlyInMinsOf(s));
                        LocalDateTime windowEnd   = coreEnd.plusMinutes(lateOutMinsOf(s));

                        if (!punchTime.isBefore(windowStart) && !punchTime.isAfter(windowEnd)) {
                            claims.add(new Claim(date, coreStart, coreEnd));
                        }
                    }
                }
            }
        }
        return claims;   // dates are supplied oldest-first, so claims stay in date order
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
