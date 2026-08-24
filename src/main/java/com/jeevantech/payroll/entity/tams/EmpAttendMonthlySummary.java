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

    @Column(name = "holiday_days")
    @Builder.Default
    private Integer holidayDays = 0;

    @Column(name = "week_off_days")
    @Builder.Default
    private Integer weekOffDays = 0;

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
}
