package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterShift;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * A manual punch-in awaiting approval. Nothing here is attendance until it is approved; approval
 * replays the stored entry through {@code AttendanceService.recordManualAttendance}.
 */
@Entity
@Table(name = "emp_manual_punch_request", indexes = {
        @Index(name = "idx_manual_punch_req_emp_date", columnList = "emp_no, attend_date"),
        @Index(name = "idx_manual_punch_req_status", columnList = "status")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpManualPunchRequest extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no", nullable = false)
    private EmpMaster employee;

    @Column(name = "attend_date", nullable = false)
    private LocalDate attendDate;

    @Column(name = "branch_id")
    private Integer branchId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shift_id", referencedColumnName = "id")
    private MasterShift shift;

    // ── Proposed ────────────────────────────────────────────────────────────
    @Column(name = "proposed_status", nullable = false, length = 30)
    private String proposedStatus;

    @Column(name = "in_time")
    private LocalTime inTime;

    @Column(name = "out_time")
    private LocalTime outTime;

    @Column(name = "overtime_mins")
    private Integer overtimeMins;

    @Column(name = "permission_mins")
    private Integer permissionMins;

    @Column(name = "on_duty_mins")
    private Integer onDutyMins;

    @Column(name = "remarks", columnDefinition = "TEXT")
    private String remarks;

    // ── Snapshot of the day when the request was raised ─────────────────────
    @Column(name = "current_status", length = 30)
    private String currentStatus;

    @Column(name = "current_first_in")
    private LocalTime currentFirstIn;

    @Column(name = "current_last_out")
    private LocalTime currentLastOut;

    @Column(name = "current_work_hours", precision = 5, scale = 2)
    private BigDecimal currentWorkHours;

    @Column(name = "current_punch_count")
    private Integer currentPunchCount;

    @Column(name = "current_is_manual_override")
    private Boolean currentIsManualOverride;

    // ── Workflow ────────────────────────────────────────────────────────────
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private String status = "PENDING";

    @Column(name = "current_level", nullable = false)
    @Builder.Default
    private Integer currentLevel = 1;

    @Column(name = "requested_by_emp_no", length = 100)
    private String requestedByEmpNo;

    @Column(name = "requested_at")
    private LocalDateTime requestedAt;

    @Column(name = "approver_emp_no", length = 100)
    private String approverEmpNo;

    @Column(name = "approver_notes", columnDefinition = "TEXT")
    private String approverNotes;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "rejected_by", length = 100)
    private String rejectedBy;

    @Column(name = "rejected_at")
    private LocalDateTime rejectedAt;

    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    @Column(name = "applied_summary_id")
    private Long appliedSummaryId;
}
