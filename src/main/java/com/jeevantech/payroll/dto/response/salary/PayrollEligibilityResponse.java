package com.jeevantech.payroll.dto.response.salary;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * Whether payroll may be run for a month — the payload behind the UI's disabled Run button.
 *
 * <p>The point of this endpoint is that the UI never has to guess, and never presents an action that
 * will fail. If {@link #canRun} is false, {@link #blockingReason} says why in a sentence a person can
 * act on, and the lists name exactly who needs fixing.</p>
 *
 * <p>Previously the Run button was always enabled and the API would either fail mid-run or — worse —
 * silently compute the whole month on unapproved DRAFT attendance.</p>
 */
@Data
@Builder
public class PayrollEligibilityResponse {

    private String payMonth;

    /** True when every prerequisite is satisfied and a production run may proceed. */
    private boolean canRun;

    /**
     * Why the run cannot proceed AT ALL. Null when {@link #canRun}.
     *
     * <p>Set only when <em>no</em> employee could be paid. Employees awaiting attendance approval or
     * missing a salary assignment are skipped individually rather than blocking the run — a month
     * always has a few stragglers, and the rest of the workforce should still get paid.</p>
     */
    private String blockingReason;

    /**
     * A non-blocking heads-up: how many will be paid, how many skipped and why. Shown before the
     * user commits to a run so the outcome is never a surprise.
     */
    private String warning;

    /** Employees that can actually be paid — finalized attendance AND an active salary assignment. */
    private int eligibleCount;

    /** Total employees in scope. */
    private int employeeCount;

    // ── Counts are authoritative; the lists below are a capped SAMPLE for display only.
    //    Returning 595 employee numbers on every page load is wasted bandwidth, and the UI only
    //    ever shows a count plus a few examples.
    private int attendanceNotFinalizedCount;
    private int missingSalaryAssignmentCount;
    private int missingBenefitDetailCount;

    /**
     * Employees whose monthly attendance is not {@code FINALIZED}.
     *
     * <p>This is a <b>hard</b> block: payroll may not run on attendance nobody has signed off.</p>
     */
    private List<String> attendanceNotFinalized;

    /** Employees with no ACTIVE salary assignment — they would be skipped. */
    private List<String> missingSalaryAssignment;

    /**
     * Employees with no benefit-detail record, so PF/ESI eligibility is unknown.
     *
     * <p>A missing record is a configuration error, never "not eligible" — both flags default to
     * false, so treating absence as ineligibility would silently stop statutory deductions.</p>
     */
    private List<String> missingBenefitDetail;

    /** True when active PF and ESI norms exist for the month. */
    private boolean benefitNormsConfigured;

    /** Which norms would apply, for display. */
    private String pfNormsEffectiveFrom;
    private String esiNormsEffectiveFrom;

    /** The active run for this month, if one already exists (its status blocks a new attempt). */
    private Long activeRunId;
    private String activeRunStatus;
    private Integer nextAttemptNo;
}
