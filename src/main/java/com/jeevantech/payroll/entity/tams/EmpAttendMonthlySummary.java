package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "emp_attend_monthly_summary",
        uniqueConstraints = @UniqueConstraint(name = "uk_monthly_summary_emp_ym",
                columnNames = {"emp_no", "summary_year", "summary_month"}),
        indexes = {
                @Index(name = "idx_monthly_summary_emp", columnList = "emp_no"),
                @Index(name = "idx_monthly_summary_ym", columnList = "summary_year, summary_month"),
                @Index(name = "idx_monthly_summary_status", columnList = "status")
        })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpAttendMonthlySummary extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "monthly_summary_id")
    private Long monthlySummaryId;

    @Version
    @Column(name = "version")
    private Long version;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emp_no", nullable = false)
    private EmpMaster employee;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "branch_id", nullable = false)
    private MasterBranch branch;

    @Column(name = "summary_year", nullable = false)
    private Integer summaryYear;

    @Column(name = "summary_month", nullable = false)
    private Integer summaryMonth;

    @Column(name = "total_working_days")
    private Integer totalWorkingDays;

    @Column(name = "present_days", precision = 8, scale = 2)
    @Builder.Default
    private BigDecimal presentDays = BigDecimal.ZERO;

    @Column(name = "absent_days", precision = 8, scale = 2)
    @Builder.Default
    private BigDecimal absentDays = BigDecimal.ZERO;

    @Column(name = "leave_days", precision = 8, scale = 2)
    @Builder.Default
    private BigDecimal leaveDays = BigDecimal.ZERO;

    @Column(name = "el_days", precision = 8, scale = 2)
    @Builder.Default
    private BigDecimal elDays = BigDecimal.ZERO;

    @Column(name = "holiday_days")
    @Builder.Default
    private Integer holidayDays = 0;

    @Column(name = "week_off_days")
    @Builder.Default
    private Integer weekOffDays = 0;

    /**
     * Holidays on which the employee actually WORKED — paid at <b>2x</b> (double wages) by the
     * salary engine, with the premium counting towards both statutory bases.
     *
     * <p>Holiday working is already detected upstream: a punch on a holiday keeps the day's status
     * as {@code HOLIDAY} but raises a {@code HOLIDAY_PUNCH} anomaly flag, which HR approves in the
     * decide-staging queue. What was missing was propagation — consolidation mapped
     * {@code HOLIDAY -> +1 holidayDays} regardless of whether the day was worked, so by the time
     * payroll read the summary a worked holiday was indistinguishable from an unworked one and the
     * 2x entitlement could not be paid. This column carries that distinction through.</p>
     */
    @Column(name = "holiday_worked_days")
    @Builder.Default
    private Integer holidayWorkedDays = 0;

    /**
     * Week-off days that qualified under the "one week off per six working days" rule.
     *
     * <p>{@code NULL} means the rule has not been applied yet — the attendance engine owns it and it
     * is an upcoming feature. While it is null the salary engine falls back to {@link #weekOffDays}.
     * When the rule lands, any week-off day that does not qualify is reclassified as {@code LEAVE}
     * (which is paid), so the pay outcome is unchanged — only the label and the leave ledger move.</p>
     */
    @Column(name = "week_off_days_paid", precision = 6, scale = 2)
    private BigDecimal weekOffDaysPaid;

    @Column(name = "on_duty_days", precision = 8, scale = 2)
    @Builder.Default
    private BigDecimal onDutyDays = BigDecimal.ZERO;

    @Column(name = "half_day_count")
    @Builder.Default
    private Integer halfDayCount = 0;

    @Column(name = "total_work_hours", precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal totalWorkHours = BigDecimal.ZERO;

    @Column(name = "lop_days", precision = 8, scale = 2)
    @Builder.Default
    private BigDecimal lopDays = BigDecimal.ZERO;

    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private String status = "DRAFT";

    /**
     * Username of the HR/admin who finalized this monthly summary.
     * Populated by {@code MonthlyAttendanceConsolidationService.finalizeForEmployee()}.
     */
    @Column(name = "finalized_by", length = 100)
    private String finalizedBy;

    /**
     * Timestamp at which this monthly summary was finalized.
     * Once set, the payroll engine treats this record as immutable for the pay period.
     */
    @Column(name = "finalized_at")
    private LocalDateTime finalizedAt;

    /**
     * True when something under this month (a daily record, a punch, an approved leave) changed after
     * the numbers above were computed. A stale summary cannot be finalized. Cleared by consolidation.
     */
    @Column(name = "is_stale", nullable = false)
    @Builder.Default
    private Boolean isStale = false;

    @Column(name = "stale_since")
    private LocalDateTime staleSince;

    /**
     * When the numbers were last computed. Captured before the daily rows are read, so an edit that
     * commits while consolidation is running still compares as newer and the row reads as stale.
     */
    @Column(name = "last_consolidated_at")
    private LocalDateTime lastConsolidatedAt;
}
