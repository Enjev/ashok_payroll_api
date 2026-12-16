package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.response.tams.ShiftInferenceComparisonResponse;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * <h1>Shadow comparison: what would change if the punches picked the shift</h1>
 *
 * <p>Replays a date range through {@link ShiftInferenceService} and reports the difference against
 * what the roster actually measured. Writes nothing. This is the number the cutover decision rests
 * on: how many days move, how far their expected minutes move, and how much of the correction
 * queue disappears.
 *
 * <h2>What it projects, and what it refuses to</h2>
 *
 * <p>Shift divergence, expected-minute movement and the late/early flags are computed exactly —
 * they depend only on the punches and the candidate shift's own thresholds.
 *
 * <p>The status projection is honest but narrower. Recomputing a verdict needs the day's effective
 * minutes, and on a part-leave day those include half a shift of leave credit that the stored row
 * does not record. Rather than guess, such days are excluded and counted in
 * {@code statusProjectionSkipped}. Overtime is not projected at all: it is gated through the
 * Overtime Approvals queue, so a projected minute is not a payable one and reporting it as though
 * it were would misstate the risk.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ShiftInferenceComparisonService {

    /**
     * Above this total edge distance, no shift really explains the day. Three hours out on both
     * punches combined is well beyond a shift swap and into "this needs a human" — which is the
     * condition {@code UNMATCHED_PUNCH} was always meant to describe.
     */
    private static final int IMPLAUSIBLE_SCORE_MINS = 180;

    private static final int MAX_SAMPLES = 25;
    private static final int HALF_DAY_MIN_ATTENDED_MINS = 240;
    private static final int MAX_PERMISSION_MINS_PER_DAY = 120;

    private final EmpAttendDailySummaryRepository dailySummaryRepository;
    private final ShiftInferenceService shiftInferenceService;
    private final ActiveShiftProvider activeShiftProvider;

    @Transactional(readOnly = true)
    public ShiftInferenceComparisonResponse compare(LocalDate fromDate, LocalDate toDate) {
        List<MasterShift> active = activeShiftProvider.activeShifts();
        Map<Integer, MasterShift> byId = new HashMap<>();
        for (MasterShift s : active) {
            if (s.getShiftId() != null) byId.put(s.getShiftId(), s);
        }

        List<Object[]> rows = dailySummaryRepository.findPunchedDaysForShiftComparison(fromDate, toDate);

        int examined = 0, agreed = 0, diverged = 0, implausible = 0;
        int expUnchanged = 0, expUp = 0, expDown = 0, expNet = 0;
        int lateNow = 0, lateAfter = 0, earlyNow = 0, earlyAfter = 0;
        int statusChanged = 0, statusSkipped = 0;

        Map<String, int[]> movements = new LinkedHashMap<>();   // "from>to" -> {days, deltaSum}
        List<ShiftInferenceComparisonResponse.SampleDay> samples = new ArrayList<>();

        for (Object[] r : rows) {
            String empNo      = (String)    r[0];
            LocalDate date    = (LocalDate) r[1];
            String status     = (String)    r[2];
            LocalTime in      = (LocalTime) r[3];
            LocalTime out     = (LocalTime) r[4];
            int permMins      = intOf(r[5]);
            int odMins        = intOf(r[6]);
            Integer usedId    = (Integer)   r[7];
            Boolean lateFlag  = (Boolean)   r[13];
            Boolean earlyFlag = (Boolean)   r[14];

            Optional<ShiftInferenceService.Inference> opt =
                    shiftInferenceService.infer(date, in, out, active);
            if (opt.isEmpty()) continue;

            examined++;
            ShiftInferenceService.Inference inf = opt.get();
            MasterShift inferred = inf.shift();

            if (inf.score() > IMPLAUSIBLE_SCORE_MINS) implausible++;

            if (Boolean.TRUE.equals(lateFlag))  lateNow++;
            if (Boolean.TRUE.equals(earlyFlag)) earlyNow++;

            // Late / early under the inferred shift. Exact: both sides come from the punches and
            // the candidate's own grace times, anchored the way the engine anchors them.
            boolean wouldBeLate  = isLate(date, in, inferred);
            boolean wouldBeEarly = isEarly(date, in, out, inferred);
            if (wouldBeLate)  lateAfter++;
            if (wouldBeEarly) earlyAfter++;

            boolean sameShift = usedId != null && usedId.equals(inferred.getShiftId());
            if (sameShift) {
                agreed++;
                continue;
            }
            diverged++;

            MasterShift used = usedId != null ? byId.get(usedId) : null;
            int expBefore = ShiftInferenceService.expectedWorkMins(used);
            int expAfter  = ShiftInferenceService.expectedWorkMins(inferred);
            int delta = expAfter - expBefore;
            expNet += delta;
            if (delta == 0)      expUnchanged++;
            else if (delta > 0)  expUp++;
            else                 expDown++;

            String key = code(used) + ">" + code(inferred);
            int[] agg = movements.computeIfAbsent(key, k -> new int[2]);
            agg[0]++;
            agg[1] += delta;

            // Status projection, where the row carries enough to do it honestly.
            String projected = null;
            if (isLeaveAffected(status)) {
                statusSkipped++;
            } else {
                projected = projectStatus(date, in, out, permMins, odMins, inferred);
                if (projected != null && !projected.equals(status)) statusChanged++;
            }

            if (samples.size() < MAX_SAMPLES) {
                samples.add(ShiftInferenceComparisonResponse.SampleDay.builder()
                        .empNo(empNo)
                        .attendDate(date)
                        .firstIn(in)
                        .lastOut(out)
                        .measuredByShift(code(used))
                        .inferredShift(code(inferred))
                        .score(inf.score())
                        .expectedMinsBefore(expBefore)
                        .expectedMinsAfter(expAfter)
                        .statusStored(status)
                        .statusProjected(projected)
                        .build());
            }
        }

        List<ShiftInferenceComparisonResponse.ShiftPair> top = movements.entrySet().stream()
                .map(e -> {
                    String[] parts = e.getKey().split(">", 2);
                    return ShiftInferenceComparisonResponse.ShiftPair.builder()
                            .fromShift(parts[0])
                            .toShift(parts.length > 1 ? parts[1] : "?")
                            .days(e.getValue()[0])
                            .expectedMinsDelta(e.getValue()[1])
                            .build();
                })
                .sorted(Comparator.comparingInt(
                        ShiftInferenceComparisonResponse.ShiftPair::getDays).reversed())
                .toList();

        log.info("Shift inference comparison {} to {}: {} days examined, {} diverged, net expected {} min",
                fromDate, toDate, examined, diverged, expNet);

        return ShiftInferenceComparisonResponse.builder()
                .fromDate(fromDate).toDate(toDate)
                .daysExamined(examined)
                .daysAgreed(agreed)
                .daysDiverged(diverged)
                .daysImplausible(implausible)
                .implausibleScoreMins(IMPLAUSIBLE_SCORE_MINS)
                .expectedMinsUnchanged(expUnchanged)
                .expectedMinsIncreased(expUp)
                .expectedMinsDecreased(expDown)
                .expectedMinsNetDelta(expNet)
                .lateInNow(lateNow).lateInAfter(lateAfter)
                .earlyOutNow(earlyNow).earlyOutAfter(earlyAfter)
                .statusWouldChange(statusChanged)
                .statusProjectionSkipped(statusSkipped)
                .topMovements(top)
                .samples(samples)
                .caveats(List.of(
                        "Nothing was written. Every figure is a replay of stored punches against the "
                                + "active shift definitions as they are right now.",
                        "Days with no punch are not examined: there is nothing to match a shift to, "
                                + "and absence is decided by the calendar, leave and on-duty instead.",
                        "Hand-entered days (is_manual_override) are excluded — no shift measured them.",
                        "Status is not projected for leave-affected days, because a part-leave day "
                                + "credits half a shift and the stored row does not say which half. "
                                + "Those days are counted in statusProjectionSkipped.",
                        "Overtime is not projected. It is gated through Overtime Approvals, so a "
                                + "projected minute is not a payable one.",
                        "Shift definitions are read live, so re-running this after editing a shift "
                                + "gives different answers — that is the point, but it means a figure "
                                + "quoted in a decision should be dated."))
                .build();
    }

    // ── projections ──────────────────────────────────────────────────────────────────────────

    /** Mirrors the engine's late-entry rule: first IN after grace in, falling back to start. */
    private boolean isLate(LocalDate date, LocalTime in, MasterShift s) {
        if (in == null || s.getStartTime() == null) return false;
        LocalTime threshold = s.getGraceInTime() != null ? s.getGraceInTime() : s.getStartTime();
        return date.atTime(in).isAfter(date.atTime(threshold));
    }

    /** Mirrors the engine's early-exit rule, with the next-day anchoring it applies. */
    private boolean isEarly(LocalDate date, LocalTime in, LocalTime out, MasterShift s) {
        if (out == null || s.getEndTime() == null || s.getStartTime() == null) return false;
        LocalTime threshold = s.getGraceOutTime() != null ? s.getGraceOutTime() : s.getEndTime();

        LocalDateTime outAbs = date.atTime(out);
        if (in != null && outAbs.isBefore(date.atTime(in))) outAbs = outAbs.plusDays(1);

        LocalDateTime thresholdAbs = date.atTime(threshold);
        if (Boolean.TRUE.equals(s.getIsNextDay()) || threshold.isBefore(s.getStartTime())) {
            thresholdAbs = thresholdAbs.plusDays(1);
        }
        return outAbs.isBefore(thresholdAbs);
    }

    /**
     * The verdict the day would reach under the inferred shift, for days where the stored row
     * carries enough to compute it. Returns null when it cannot be computed honestly.
     *
     * <p>Follows the engine's order: raw duration, less break, plus on-duty, plus capped
     * permission, then the ratio and the half-day pair.
     */
    private String projectStatus(LocalDate date, LocalTime in, LocalTime out,
                                 int permMins, int odMins, MasterShift s) {
        if (in == null || out == null) {
            // Half a pair is an anomaly whichever shift measures it, so the shift makes no
            // difference here and there is nothing to report.
            return null;
        }
        LocalDateTime inAbs = date.atTime(in);
        LocalDateTime outAbs = date.atTime(out);
        if (outAbs.isBefore(inAbs)) outAbs = outAbs.plusDays(1);

        long raw = java.time.Duration.between(inAbs.truncatedTo(java.time.temporal.ChronoUnit.MINUTES),
                outAbs.truncatedTo(java.time.temporal.ChronoUnit.MINUTES)).toMinutes();
        int brk = s.getBreakDurationMins() != null ? s.getBreakDurationMins() : 0;
        long actual = Math.max(0, raw - brk);

        long attended  = actual + odMins;
        long effective = attended + Math.min(permMins, MAX_PERMISSION_MINS_PER_DAY);

        int expected = ShiftInferenceService.expectedWorkMins(s);
        double ratio = expected > 0 ? (double) effective / expected : 1.0;
        boolean clearsHalfDay = attended >= HALF_DAY_MIN_ATTENDED_MINS && ratio >= 0.5;

        if (ratio >= 1.0
                || effective + AttendanceService.graceForgivenMins(s, date, inAbs, outAbs) >= expected)
                               return odMins > 0 ? "ON_DUTY" : "PRESENT";
        if (clearsHalfDay)     return odMins > 0 ? "HALF_DAY_ON_DUTY" : "HALF_DAY";
        return "ANOMALY";
    }

    private boolean isLeaveAffected(String status) {
        return status != null && status.contains("LEAVE");
    }

    private static String code(MasterShift s) {
        return s == null ? "(none)" : s.getShiftCode();
    }

    private static int intOf(Object o) {
        return o instanceof Number n ? n.intValue() : 0;
    }
}
