package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.master.MasterShift;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * <h1>Which shift do these punches belong to?</h1>
 *
 * <p>The engine has always taken the day's shift from {@code emp_shift_roster}. On the floor people
 * swap shifts without the roster following them, and the consequence is not cosmetic: every
 * threshold the verdict applies — grace in, grace out, break, expected minutes, and therefore the
 * half-day line and the overtime minutes — is read off that shift. A roster that is a day out of
 * date does not merely mislabel the day, it measures it against the wrong clock.
 *
 * <p>This service answers the question from the punches instead, and deliberately without
 * consulting the roster at all.
 *
 * <h2>The score</h2>
 *
 * <p>A candidate shift is scored by how far its two edges sit from the two punches:</p>
 *
 * <pre>
 *   both punches   score = |in − start| + |out − end|
 *   only an IN     score = |in − start|
 *   only an OUT    score = |out − end|
 * </pre>
 *
 * <p>Lowest score wins; {@code 0} is an exact match on both edges.</p>
 *
 * <h2>Why both edges, and not the nearest start</h2>
 *
 * <p>This is the second attempt. Matching on the IN alone — "closest start time" — was in the
 * engine once and was reverted for a specific failure recorded in
 * {@code AttendanceService.createDailySummary}: an employee rostered on Shift-1 (06:00–14:00) who
 * punched in at 08:35 matched General-1 (08:30–17:30), so the day was measured at 510 expected
 * minutes instead of 480 and a 2 h 35 m late arrival was recorded as on time.
 *
 * <p>Scoring both edges reverses exactly that case. For an 08:35 in and a 14:10 out:</p>
 *
 * <pre>
 *   Shift-1     |08:35−06:00| + |14:10−14:00| = 155 + 10 = 165   ← wins, correctly
 *   General-1   |08:35−08:30| + |14:10−17:30| =   5 + 200 = 205
 * </pre>
 *
 * <p>The departure is what disambiguates a late arrival from a different shift, which is why a
 * single timestamp can never be enough when shift windows overlap. With the mill's five active
 * shifts they overlap heavily, and General-1 and General-2 are fifteen minutes apart and otherwise
 * identical — a pair no IN-only rule can separate at all.
 *
 * <h2>No roster, not even as a tie-break</h2>
 *
 * <p>Ties are broken by earliest {@code startTime} and then by {@code shiftId}: deterministic, and
 * independent of what anybody was allocated. That is a deliberate product decision — the roster
 * stays as the record of who was <em>supposed</em> to be where, and reporting on the difference is
 * what makes it useful, but it takes no part in measuring a day.
 *
 * <p>This class holds no state and touches no repository, so the whole matcher is testable against
 * a literal list of shifts.
 */
@Slf4j
@Service
public class ShiftInferenceService {

    /** Which punches the score was computed from — recorded so a day can be explained later. */
    public enum Basis { BOTH_EDGES, IN_ONLY, OUT_ONLY }

    /** Where the shift that measured a day came from. Written to {@code shift_source}. */
    public enum Source { ROSTER, INFERRED, FALLBACK }

    /**
     * @param shift the best-matching shift
     * @param score total edge distance in minutes; 0 is exact
     * @param basis which punches produced that score
     */
    public record Inference(MasterShift shift, int score, Basis basis) {}

    /**
     * The shift whose edges sit closest to the day's punches.
     *
     * @param attendDate    the date the punches were attributed to; both times are anchored to it
     * @param firstIn       earliest resolved IN, or null
     * @param lastOut       latest resolved OUT, or null
     * @param activeShifts  the candidates — normally every active shift
     * @return empty when there is no punch to match, or no candidate to match it against
     */
    public Optional<Inference> infer(LocalDate attendDate,
                                     LocalTime firstIn,
                                     LocalTime lastOut,
                                     List<MasterShift> activeShifts) {

        if (attendDate == null || activeShifts == null || activeShifts.isEmpty()) {
            return Optional.empty();
        }
        if (firstIn == null && lastOut == null) {
            // A day with no punches has nothing to infer from. It also needs nothing: absence is
            // decided by the calendar, leave and on-duty, none of which read a shift.
            return Optional.empty();
        }

        LocalDateTime inAbs  = firstIn != null ? attendDate.atTime(firstIn)  : null;
        LocalDateTime outAbs = lastOut != null ? attendDate.atTime(lastOut) : null;

        // The summary stores both punches as LocalTime, so a night shift's 06:12 departure looks
        // like it precedes its own 21:48 arrival. An OUT before the IN can only mean the next day;
        // resolving it here rather than per-candidate keeps the pair stable whichever shift wins.
        if (inAbs != null && outAbs != null && outAbs.isBefore(inAbs)) {
            outAbs = outAbs.plusDays(1);
        }

        Basis basis = (inAbs != null && outAbs != null) ? Basis.BOTH_EDGES
                    : (inAbs != null ? Basis.IN_ONLY : Basis.OUT_ONLY);

        MasterShift best = null;
        int bestScore = Integer.MAX_VALUE;

        // Sorted so the tie-break is a property of the traversal rather than of the caller's list
        // order, which otherwise makes the winner depend on however the rows came back.
        List<MasterShift> ordered = activeShifts.stream()
                .filter(s -> s != null && s.getStartTime() != null && s.getEndTime() != null)
                .sorted(Comparator.comparing(MasterShift::getStartTime)
                        .thenComparing(s -> s.getShiftId() != null ? s.getShiftId() : Integer.MAX_VALUE))
                .toList();

        for (MasterShift s : ordered) {
            int score = score(attendDate, inAbs, outAbs, s);
            if (score < bestScore) {
                bestScore = score;
                best = s;
            }
        }

        if (best == null) return Optional.empty();

        log.debug("shift inference on {}: in={} out={} -> [{}] score={} basis={}",
                attendDate, firstIn, lastOut, best.getShiftCode(), bestScore, basis);
        return Optional.of(new Inference(best, bestScore, basis));
    }

    /** Total distance in minutes from the shift's edges to whichever punches exist. */
    private int score(LocalDate attendDate, LocalDateTime inAbs, LocalDateTime outAbs, MasterShift s) {
        LocalDateTime startAbs = attendDate.atTime(s.getStartTime());
        LocalDateTime endAbs   = endOf(attendDate, s);

        int total = 0;
        if (inAbs  != null) total += absMinutes(inAbs,  startAbs);
        if (outAbs != null) total += absMinutes(outAbs, endAbs);
        return total;
    }

    /**
     * The shift's end as an absolute instant on {@code attendDate}.
     *
     * <p>{@code isNextDay} is the switch that makes a night shift computable, and the legacy guard
     * below matters because rows exist where {@code endTime < startTime} without the flag set —
     * without it, a 22:00→06:00 shift measures as minus sixteen hours.
     */
    private LocalDateTime endOf(LocalDate attendDate, MasterShift s) {
        LocalDateTime endAbs = attendDate.atTime(s.getEndTime());
        if (Boolean.TRUE.equals(s.getIsNextDay())) {
            return endAbs.plusDays(1);
        }
        if (s.getEndTime().isBefore(s.getStartTime())) {
            return endAbs.plusDays(1);
        }
        return endAbs;
    }

    /** What the engine falls back to when a day has no shift at all. */
    public static final int DEFAULT_EXPECTED_WORK_MINS = 8 * 60;

    /**
     * The shift's expected working minutes — the denominator the verdict divides by.
     *
     * <p>Mirrors {@code AttendanceService.resolveExpectedWorkMins}, which is private to the
     * engine. The duplication is deliberate rather than reaching into the engine: this is read by
     * the comparison report, and a report that quietly computed "expected" differently from the
     * thing it is reporting on would be worse than no report. {@code ShiftInferenceServiceTest}
     * pins the two implementations together so they cannot drift apart unnoticed.
     */
    public static int expectedWorkMins(MasterShift shift) {
        if (shift == null) return DEFAULT_EXPECTED_WORK_MINS;
        if (shift.getWorkDurationMins() != null && shift.getWorkDurationMins() > 0) {
            return shift.getWorkDurationMins();
        }
        if (shift.getStartTime() == null || shift.getEndTime() == null) {
            return DEFAULT_EXPECTED_WORK_MINS;
        }
        LocalDate ref = LocalDate.of(2000, 1, 1);
        LocalDateTime startDt = ref.atTime(shift.getStartTime());
        LocalDateTime endDt   = ref.atTime(shift.getEndTime());
        if (Boolean.TRUE.equals(shift.getIsNextDay()) || startDt.isAfter(endDt)) {
            endDt = endDt.plusDays(1);
        }
        int gross = (int) Duration.between(startDt, endDt).toMinutes();
        int brk   = shift.getBreakDurationMins() != null ? shift.getBreakDurationMins() : 0;
        int net   = gross - brk;
        return net > 0 ? net : DEFAULT_EXPECTED_WORK_MINS;
    }

    private int absMinutes(LocalDateTime a, LocalDateTime b) {
        return (int) Math.abs(Duration.between(a, b).toMinutes());
    }
}
