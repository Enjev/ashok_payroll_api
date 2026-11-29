package com.jeevantech.payroll.entity.salary;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.envers.Audited;
import org.hibernate.envers.RelationTargetAuditMode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
// One-live-payslip-per-employee-month is enforced by the partial unique index
// uq_payslip_emp_month_active (WHERE is_active); a plain UNIQUE (emp_no, pay_month) would stop a
// recalled run's retained payslips living alongside the republished one.
@Table(name = "emp_payslip")
@Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpPayslip extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no")
    private EmpMaster employee;

    /**
     * The PayrollRun that generated this payslip.
     * Required for scoped revert: only payslips from the reverted run are deleted.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payroll_run_id")
    private PayrollRun payrollRun;

    @Column(name = "pay_month", nullable = false, length = 7)
    private String payMonth;

    @Column(name = "working_days")
    private Integer workingDays;

    @Column(name = "lop_days", precision = 5, scale = 2)
    private BigDecimal lopDays;

    @Column(name = "paid_days", precision = 5, scale = 2)
    private BigDecimal paidDays;

    @Column(name = "gross_earnings", precision = 15, scale = 2)
    private BigDecimal grossEarnings;

    @Column(name = "total_deductions", precision = 15, scale = 2)
    private BigDecimal totalDeductions;

    @Column(name = "net_pay", precision = 15, scale = 2)
    private BigDecimal netPay;

    @Column(name = "tds_deducted", precision = 12, scale = 2)
    private BigDecimal tdsDeducted;

    @Column(name = "pf_employee", precision = 12, scale = 2)
    private BigDecimal pfEmployee;

    @Column(name = "pf_employer", precision = 12, scale = 2)
    private BigDecimal pfEmployer;

    @Column(name = "esi_employee", precision = 12, scale = 2)
    private BigDecimal esiEmployee;

    @Column(name = "esi_employer", precision = 12, scale = 2)
    private BigDecimal esiEmployer;

    @Column(name = "pdf_url", columnDefinition = "TEXT")
    private String pdfUrl;

    @Column(name = "status", length = 20)
    private String status;

    @Column(name = "generated_at")
    private LocalDateTime generatedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "published_by", referencedColumnName = "emp_no")
    private EmpMaster publishedBy;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;


    // ══════════════════════════════════════════════════════════════════════════
    //  INPUT PROVENANCE — the numbers the salary engine was given, not just what
    //  it produced. This is what lets a payslip explain itself months later, and
    //  what makes an attempt-to-attempt diff meaningful after a rerun.
    //  See service/salary/engine/package-info.java for the formula these describe.
    // ══════════════════════════════════════════════════════════════════════════

    /** W — worked days (PRESENT + ON_DUTY; a half-day counts 0.5). Paid 1x. */
    @Column(name = "worked_days", precision = 6, scale = 2)
    private BigDecimal workedDays;

    /** O — week-off days. Paid 1x for MONTHLY; always zero for DAILY. */
    @Column(name = "week_off_days", precision = 6, scale = 2)
    private BigDecimal weekOffDays;

    /** H — holidays not worked. Paid 1x. */
    @Column(name = "holiday_days", precision = 6, scale = 2)
    private BigDecimal holidayDays;

    /** H_dw — holidays WORKED. Paid <b>2x</b> (double wages), and the premium counts towards both statutory bases. */
    @Column(name = "holiday_worked_days", precision = 6, scale = 2)
    private BigDecimal holidayWorkedDays;

    /** L — approved paid leave (EL / CL). Paid 1x. */
    @Column(name = "paid_leave_days", precision = 6, scale = 2)
    private BigDecimal paidLeaveDays;

    /** A — absent / LOP. Paid 0x. <b>Derived</b> as the residual of the calendar, never read directly. */
    @Column(name = "absent_days", precision = 6, scale = 2)
    private BigDecimal absentDays;

    /** D — the proration denominator. Zero for DAILY, which has no denominator. */
    @Column(name = "denominator_days")
    private Integer denominatorDays;

    /** P — paid-day WEIGHT. Not a count: a worked holiday contributes 2.0. */
    @Column(name = "paid_weight", precision = 8, scale = 2)
    private BigDecimal paidWeight;

    /**
     * f — proration factor. P/D for MONTHLY, or the paid day count for DAILY.
     * <b>May legitimately exceed 1.0</b> when holiday-work premiums apply. Never clamp it.
     */
    @Column(name = "proration_factor", precision = 12, scale = 6)
    private BigDecimal prorationFactor;

    /** PF base after the flat ceiling cap — the figure the 12% was actually applied to. */
    @Column(name = "pf_base", precision = 15, scale = 2)
    private BigDecimal pfBase;

    /** ESI base after the flat ceiling cap. Includes the incentive when ESI-flagged; excludes WA. */
    @Column(name = "esi_base", precision = 15, scale = 2)
    private BigDecimal esiBase;

    /** Employer EPS 8.33% — the pension-scheme share. */
    @Column(name = "pf_eps", precision = 12, scale = 2)
    private BigDecimal pfEps;

    /**
     * Employer EPF 3.67%, computed as {@code (12% - EPS)} rather than as its own percentage,
     * so that EPF + EPS always equals the 12% remitted to EPFO.
     */
    @Column(name = "pf_epf", precision = 12, scale = 2)
    private BigDecimal pfEpf;

    /** EDLI — company cost, never deducted from the employee. */
    @Column(name = "pf_edli", precision = 12, scale = 2)
    private BigDecimal pfEdli;

    /** EPF admin + EDLI admin — company cost, never deducted. */
    @Column(name = "pf_admin", precision = 12, scale = 2)
    private BigDecimal pfAdmin;

    /** MONTHLY or DAILY — which formula produced this entry. */
    @Column(name = "salary_type", length = 20)
    private String salaryType;

    /** ACTUAL_MONTH_DAYS | FIXED_30_DAYS | FIXED_26_DAYS — how D was chosen. */
    @Column(name = "calculation_type", length = 30)
    private String calculationType;

    /** Human-readable explanations: a cap that bit, a zero deduction and why, a factor above 1.0. */
    @Column(name = "computation_notes", columnDefinition = "TEXT")
    private String computationNotes;

    /** Earned Leave days paid out on this payslip. */
    @Column(name = "el_encashed_days", precision = 8, scale = 2)
    private BigDecimal elEncashedDays;

    /** EL balance left after this month. */
    @Column(name = "el_balance_days", precision = 8, scale = 2)
    private BigDecimal elBalanceDays;

    /** False until the employee reaches 240 worked days; the payslip prints "Nil" instead of a balance. */
    @Column(name = "el_eligible")
    private Boolean elEligible;

    /**
     * FALSE once this entry belongs to a reverted, discarded or superseded run.
     * Reverting DEACTIVATES rather than deletes, so history stays inspectable and an
     * attempt-to-attempt diff is possible. Enforced at the run level by a partial unique index.
     */
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @OneToMany(mappedBy = "payslip", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<EmpPayslipLine> lines = new ArrayList<>();
}
