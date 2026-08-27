package com.jeevantech.payroll.entity.salary;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * One row per payroll-run state transition — who did what, when, why, to how many employees, and
 * what it cost.
 *
 * <p>This replaces the previous approach of string-appending run detail into
 * {@code payroll_run.remarks}, which was neither queryable nor diffable, could not be reported on,
 * and grew unbounded across attempts. Anything Finance or an auditor might ask about a run should be
 * answerable with a {@code SELECT} against this table rather than by parsing prose.</p>
 *
 * <p>Rows are append-only. Nothing here is ever updated or deleted, and the table is small enough
 * that it can be retained indefinitely.</p>
 */
@Entity
@Table(name = "payroll_run_audit",
       indexes = {
               @Index(name = "idx_payroll_run_audit_run",    columnList = "run_id"),
               @Index(name = "idx_payroll_run_audit_month",  columnList = "pay_month"),
               @Index(name = "idx_payroll_run_audit_action", columnList = "action"),
               @Index(name = "idx_payroll_run_audit_at",     columnList = "action_at")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PayrollRunAudit extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "run_id", nullable = false)
    private Long runId;

    /** Which attempt of the month this transition belongs to. */
    @Column(name = "attempt_no")
    private Integer attemptNo;

    @Column(name = "pay_month", nullable = false, length = 7)
    private String payMonth;

    /**
     * CREATE · COMPUTE · APPROVE · UNAPPROVE · PUBLISH · RECALL · DISCARD · RECOMPUTE · FAIL.
     * See {@link PayrollRunAction} for the canonical values.
     */
    @Column(name = "action", nullable = false, length = 30)
    private String action;

    @Column(name = "from_status", length = 20)
    private String fromStatus;

    @Column(name = "to_status", length = 20)
    private String toStatus;

    @Column(name = "actor_emp_no", length = 50)
    private String actorEmpNo;

    @Column(name = "actor_username", length = 100)
    private String actorUsername;

    @Column(name = "action_at", nullable = false)
    private LocalDateTime actionAt;

    /**
     * Mandatory for RECALL, DISCARD and UNAPPROVE, and for any privileged override of the revert
     * window. An irreversible action without a recorded reason is not auditable.
     */
    @Column(name = "reason", columnDefinition = "TEXT")
    private String reason;

    /** {@code ALL}, or a description of the employee subset when a rerun was scoped. */
    @Column(name = "scope", length = 30)
    private String scope;

    @Column(name = "employee_count")
    private Integer employeeCount;

    @Column(name = "skipped_count")
    private Integer skippedCount;

    @Column(name = "failed_count")
    private Integer failedCount;

    /** Run totals so Finance can reconcile without re-summing every entry. */
    @Column(name = "sum_gross", precision = 18, scale = 2)
    private BigDecimal sumGross;

    @Column(name = "sum_deductions", precision = 18, scale = 2)
    private BigDecimal sumDeductions;

    @Column(name = "sum_net", precision = 18, scale = 2)
    private BigDecimal sumNet;

    /**
     * When the attendance this attempt consumed was finalized. Without it, a rerun following an
     * attendance correction cannot be explained — the numbers moved and nothing records why.
     */
    @Column(name = "attendance_finalized_at")
    private LocalDateTime attendanceFinalizedAt;

    /** Which PF norms row applied, by effective date. Matters for retro and arrears runs. */
    @Column(name = "pf_norms_effective_from")
    private LocalDate pfNormsEffectiveFrom;

    @Column(name = "esi_norms_effective_from")
    private LocalDate esiNormsEffectiveFrom;

    /**
     * TRUE when any employee in this run fell back to non-finalized (DRAFT) attendance.
     *
     * <p>With the finalization gate enforced this should always be FALSE for a production run. It
     * exists as a column rather than only a log line so that a violation is visible <em>in data</em>
     * — the previous engine silently degraded an entire run to draft attendance when even one
     * employee was unfinalized, and set a flag that nothing ever read.</p>
     */
    @Column(name = "used_draft_attendance", nullable = false)
    @Builder.Default
    private Boolean usedDraftAttendance = false;

    @Column(name = "duration_ms")
    private Long durationMs;

    /** Which build of the engine produced these numbers, for post-hoc comparison. */
    @Column(name = "engine_version", length = 30)
    private String engineVersion;
}
