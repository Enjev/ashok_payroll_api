package com.jeevantech.payroll.entity.salary;

/**
 * The canonical set of payroll-run transitions written to {@link PayrollRunAudit}.
 *
 * <p>The full state machine, including which transitions require a reason:</p>
 * <pre>
 *   from                      action        to                    reason required?
 *   ------------------------------------------------------------------------------
 *   (none)                    CREATE        DRAFT                 no
 *   DRAFT                     COMPUTE       COMPUTED / FAILED     no
 *   DRAFT | COMPUTED          DISCARD       DISCARDED (inactive)   YES
 *   COMPUTED                  RECOMPUTE     new attempt            no
 *   COMPUTED                  APPROVE       APPROVED               no
 *   APPROVED                  UNAPPROVE     COMPUTED               YES
 *   APPROVED                  PUBLISH       PUBLISHED              no
 *   PUBLISHED                 RECALL        REVERTED (inactive)    YES
 *   REVERTED | DISCARDED      (new run)     new active attempt     no
 * </pre>
 *
 * <p>Terminal states are {@code PUBLISHED}, {@code REVERTED} and {@code DISCARDED}. From a terminal
 * state the only way forward is a new attempt — nothing is ever edited in place, and nothing is
 * ever deleted.</p>
 */
public enum PayrollRunAction {

    /** A new run (or a new attempt for a month) was created in DRAFT. */
    CREATE,

    /** Computation ran. Ends in COMPUTED, or FAILED with the reason recorded. */
    COMPUTE,

    /** Recomputed into a NEW attempt; the previous attempt becomes SUPERSEDED and inactive. */
    RECOMPUTE,

    /** Approved by someone other than the person who triggered it (two-person integrity). */
    APPROVE,

    /** Approval withdrawn, back to COMPUTED. Reason mandatory. */
    UNAPPROVE,

    /** Payslips generated and published. */
    PUBLISH,

    /**
     * A published run recalled. Its payslips are DEACTIVATED, never deleted, so the figures people
     * were paid stay inspectable. Reason mandatory.
     */
    RECALL,

    /** A DRAFT or COMPUTED run abandoned before any payslip existed. Reason mandatory. */
    DISCARD,

    /** Computation failed. The reason carries the error. */
    FAIL
}
