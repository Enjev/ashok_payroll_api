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
@Table(name = "emp_attend_decide_staging",
       indexes = {
           @Index(name = "idx_decide_emp", columnList = "emp_no"),
           @Index(name = "idx_decide_date", columnList = "attend_date"),
           @Index(name = "idx_decide_decision", columnList = "decision"),
           @Index(name = "idx_decide_flag", columnList = "flag_type"),
           @Index(name = "idx_decide_summary", columnList = "summary_id"),
           @Index(name = "idx_decide_branch", columnList = "branch_id")
       },
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_decide_summary_flag", columnNames = {"summary_id", "flag_type"})
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpAttendDecideStaging extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "decide_id")
    private Long decideId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "summary_id", nullable = false)
    private EmpAttendDailySummary dailySummary;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false)
    private EmpMaster employee;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id", nullable = false)
    private MasterBranch branch;

    @Column(name = "attend_date", nullable = false)
    private LocalDate attendDate;

    // ── Original values (from raw punch / summary) ──

    @Column(name = "original_in_time")
    private LocalTime originalInTime;

    @Column(name = "original_out_time")
    private LocalTime originalOutTime;

    @Column(name = "original_ot_mins")
    @Builder.Default
    private Integer originalOtMins = 0;

    @Column(name = "original_work_hours", precision = 5, scale = 2)
    private BigDecimal originalWorkHours;

    @Column(name = "original_status", length = 30)
    private String originalStatus;

    // ── Admin decided values ──

    @Column(name = "decided_in_time")
    private LocalTime decidedInTime;

    @Column(name = "decided_out_time")
    private LocalTime decidedOutTime;

    @Column(name = "decided_ot_mins")
    private Integer decidedOtMins;

    @Column(name = "decided_work_hours", precision = 5, scale = 2)
    private BigDecimal decidedWorkHours;

    @Column(name = "decided_status", length = 30)
    private String decidedStatus;

    /** The day's stints as the reviewer entered them (JSON, see AttendanceStints); null when not decided by stint. */
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    @Column(name = "decided_stints", columnDefinition = "jsonb")
    private String decidedStints;

    // ── Flag & decision ──

    /**
     * Why this record is flagged.
     * Values: EARLY_IN, EARLY_OUT, LATE_IN, LATE_OUT,
     *         MISSED_IN, MISSED_OUT, OT_ABOVE_THRESHOLD, SPLIT_SESSIONS,
     *         HOLIDAY_PUNCH, WEEKOFF_PUNCH, ANOMALY
     */
    @Column(name = "flag_type", nullable = false, length = 50)
    private String flagType;

    /**
     * Decision status.
     * PENDING — awaiting admin review
     * APPROVED — approved as-is (original values kept)
     * EDITED — admin overwritten punch times / OT / status
     * REJECTED — record rejected, hidden from register
     */
    @Column(name = "decision", nullable = false, length = 20)
    @Builder.Default
    private String decision = "PENDING";

    @Column(name = "decided_by", length = 50)
    private String decidedBy;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @Column(name = "admin_remarks", columnDefinition = "TEXT")
    private String adminRemarks;

    // ── Display helpers (denormalized for query performance) ──

    @Column(name = "shift_name", length = 100)
    private String shiftName;

    @Column(name = "emp_name", length = 200)
    private String empName;
}
