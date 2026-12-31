package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Entity
@Table(name = "emp_overtime", indexes = {
        @Index(name = "idx_ot_emp", columnList = "emp_no"),
        @Index(name = "idx_ot_branch", columnList = "branch_id"),
        @Index(name = "idx_ot_date", columnList = "overtime_date"),
        @Index(name = "idx_ot_status", columnList = "status"),
        @Index(name = "idx_ot_approver", columnList = "approver_emp_no"),
        @Index(name = "idx_ot_source", columnList = "source"),
        @Index(name = "idx_ot_decide", columnList = "decide_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpOvertime extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "overtime_id")
    private Long overtimeId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false)
    private EmpMaster employee;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id", nullable = false)
    private MasterBranch branch;

    @Column(name = "overtime_date", nullable = false)
    private LocalDate overtimeDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "summary_id")
    private EmpAttendDailySummary dailySummary;

    @Column(name = "ot_start_time", nullable = false)
    private LocalTime otStartTime;

    @Column(name = "ot_end_time", nullable = false)
    private LocalTime otEndTime;

    @Column(name = "ot_minutes", nullable = false)
    private Integer otMinutes;

    @Column(name = "ot_rate_multiplier", precision = 3, scale = 1)
    @Builder.Default
    private BigDecimal otRateMultiplier = BigDecimal.ONE;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approver_emp_no")
    private EmpMaster approver;

    @Column(name = "decided_by_support", length = 200)
    private String decidedBySupport;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private String status = "PENDING"; // PENDING, APPROVED, REJECTED

    @Column(name = "reason", columnDefinition = "TEXT")
    private String reason;

    @Column(name = "comments", columnDefinition = "TEXT")
    private String comments;

    /**
     * Where this request came from.
     * EMPLOYEE_REQUEST  — the employee applied for it themselves (Apply Overtime).
     * ATTENDANCE_CORRECTION — the attendance correction (decide) page raised it on the
     *   employee's behalf. These are the only rows whose approval writes minutes back onto
     *   emp_attend_daily_summary.overtime_mins, which is what the payout engine reads.
     * WORK_MANAGEMENT — raised for task and machine work beyond shift hours. It is not written
     *   onto the daily summary: the payout takes, per day, the larger of the summary's minutes
     *   and this request's, so time the punches already show is paid once.
     */
    @Column(name = "source", nullable = false, length = 30)
    @Builder.Default
    private String source = SOURCE_EMPLOYEE_REQUEST;

    /**
     * emp_attend_decide_staging.decide_id that raised this row. Plain column rather than a
     * {@code @ManyToOne} so the two entities do not reference each other in a cycle.
     */
    @Column(name = "decide_id")
    private Long decideId;

    public static final String SOURCE_EMPLOYEE_REQUEST = "EMPLOYEE_REQUEST";
    public static final String SOURCE_ATTENDANCE_CORRECTION = "ATTENDANCE_CORRECTION";
    public static final String SOURCE_WORK_MANAGEMENT = "WORK_MANAGEMENT";
}
