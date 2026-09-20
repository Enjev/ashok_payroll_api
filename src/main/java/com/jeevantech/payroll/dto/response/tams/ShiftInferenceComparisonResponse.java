package com.jeevantech.payroll.dto.response.tams;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * What would change if the punches, rather than the roster, decided each day's shift.
 *
 * <p>Read-only. Produced by replaying a date range through the matcher without writing anything,
 * so the numbers here are the evidence for or against the cutover — and, afterwards, the
 * explanation for why a month's figures moved.
 */
@Data
@Builder
public class ShiftInferenceComparisonResponse {

    private LocalDate fromDate;
    private LocalDate toDate;

    /** Days with at least one punch and no manual override — the only days that can be compared. */
    private int daysExamined;

    /** Days where the matcher chose the shift that already measured the day. */
    private int daysAgreed;

    /** Days where it chose a different one. These are the days a cutover would change. */
    private int daysDiverged;

    /** Days whose punches matched nothing well — the score exceeded {@link #implausibleScoreMins}. */
    private int daysImplausible;

    /** The score above which a day is counted implausible rather than matched. */
    private int implausibleScoreMins;

    // ── What the divergence would do to pay ──────────────────────────────────────────────────

    /** Divergent days whose expected minutes would not move (a pay-neutral swap). */
    private int expectedMinsUnchanged;
    private int expectedMinsIncreased;
    private int expectedMinsDecreased;

    /** Net movement in expected minutes across the range; a proxy for the size of the pay risk. */
    private int expectedMinsNetDelta;

    // ── What it would do to the correction queue ─────────────────────────────────────────────

    private int lateInNow;
    private int lateInAfter;
    private int earlyOutNow;
    private int earlyOutAfter;

    // ── What it would do to verdicts ─────────────────────────────────────────────────────────

    /** Days whose projected status differs from the stored one. */
    private int statusWouldChange;

    /**
     * Days excluded from the status projection because leave credits half a shift and the stored
     * row does not carry which half. Counted rather than guessed.
     */
    private int statusProjectionSkipped;

    /** Rostered-shift to inferred-shift movements, commonest first. */
    private List<ShiftPair> topMovements;

    /** A readable handful of divergent days, for spot-checking against the real records. */
    private List<SampleDay> samples;

    /** Stated limits of this projection, so the numbers are not read as more than they are. */
    private List<String> caveats;

    @Data
    @Builder
    public static class ShiftPair {
        private String fromShift;
        private String toShift;
        private int days;
        private int expectedMinsDelta;
    }

    @Data
    @Builder
    public static class SampleDay {
        private String empNo;
        private LocalDate attendDate;
        private LocalTime firstIn;
        private LocalTime lastOut;
        private String measuredByShift;
        private String inferredShift;
        private int score;
        private int expectedMinsBefore;
        private int expectedMinsAfter;
        private String statusStored;
        private String statusProjected;
    }
}
