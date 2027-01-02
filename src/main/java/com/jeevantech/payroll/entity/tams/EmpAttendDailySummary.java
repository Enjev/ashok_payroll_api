package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterShift;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@EntityListeners(com.jeevantech.payroll.service.attendance.AttendanceWriteListener.class)
@Table(name = "emp_attend_daily_summary",
       indexes = {
           @Index(name = "idx_summary_emp", columnList = "emp_no"),
           @Index(name = "idx_summary_branch", columnList = "branch_id"),
           @Index(name = "idx_summary_date", columnList = "attend_date"),
           @Index(name = "idx_summary_status", columnList = "status")
       },
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_summary_emp_date", columnNames = {"emp_no", "attend_date"})
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpAttendDailySummary extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "summary_id")
    private Long summaryId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false)
    private EmpMaster employee;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id", nullable = false)
    private MasterBranch branch;

    @Column(name = "attend_date", nullable = false)
    private LocalDate attendDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shift_id")
    private MasterShift shift;

    @Column(name = "first_in_time")
    private LocalTime firstInTime;

    @Column(name = "last_out_time")
    private LocalTime lastOutTime;

    @Column(name = "total_work_hours", precision = 5, scale = 2)
    private BigDecimal totalWorkHours;

    @Column(name = "status", nullable = false, length = 30)
    @Builder.Default
    private String status = "ABSENT"; // PRESENT, ABSENT, HALF_DAY, HOLIDAY, LEAVE, WEEK_OFF

    @Column(name = "is_late_entry", nullable = false)
    @Builder.Default
    private Boolean isLateEntry = false;

    @Column(name = "is_early_exit", nullable = false)
    @Builder.Default
    private Boolean isEarlyExit = false;

    @Column(name = "overtime_mins")
    @Builder.Default
    private Integer overtimeMins = 0;

    @Column(name = "permission_mins")
    @Builder.Default
    private Integer permissionMins = 0;

    @Column(name = "on_duty_mins")
    @Builder.Default
    private Integer onDutyMins = 0;

    @Column(name = "on_duty_location", length = 255)
    private String onDutyLocation;

    @Column(name = "is_manual_override", nullable = false)
    @Builder.Default
    private Boolean isManualOverride = false;

    // ==================== Action-Required Fields ====================

    /**
     * True if this attendance record needs HR review.
     * Set when: MISSED_IN, MISSED_OUT, WORKED_ON_LEAVE, WORKED_ON_HOLIDAY, WORKED_ON_WEEKOFF.
     */
    // ── Shift inference (shadow mode) ─────────────────────────────────────────────────────────
    //
    // Which shift measured this day, and which one the punches actually look like. While the
    // roster is still authoritative these record what the matcher WOULD have chosen, so the two
    // can be compared over real history before a single day's pay changes. After the cutover the
    // roles swap: shift_id carries the inferred shift and rostered_shift_id keeps what was
    // allocated. shift_source is what tells the two situations apart on any given row.

    /** ROSTER, INFERRED or FALLBACK — where {@link #shift} came from. */
    @Column(name = "shift_source", length = 16)
    private String shiftSource;

    /** The shift the punch times best match, by total edge distance. Audit record, not a FK. */
    @Column(name = "inferred_shift_id")
    private Integer inferredShiftId;

    /** What the roster said for this employee on this date. */
    @Column(name = "rostered_shift_id")
    private Integer rosteredShiftId;

    /** Winning edge distance in minutes; 0 is an exact match on both punches. */
    @Column(name = "inference_score")
    private Integer inferenceScore;

    /** How many work sessions the day's taps split into (see {@code WorkSessions}). */
    @Column(name = "session_count")
    private Integer sessionCount;

    /**
     * Minutes between first-in and last-out that fall outside every work session — not worked, so
     * counted neither as work hours nor as overtime. 0 for a one-session day.
     */
    @Column(name = "unworked_gap_mins")
    private Integer unworkedGapMins;

    /** Stints of the approved correction (JSON, see AttendanceStints); null when not decided by stint. */
    @org.hibernate.annotations.JdbcTypeCode(org.hibernate.type.SqlTypes.JSON)
    @Column(name = "approved_stints", columnDefinition = "jsonb")
    private String approvedStints;

    /** Minutes a day is short because of time out in the middle of it; null when it is not. */
    @Column(name = "midday_short_mins")
    private Integer middayShortMins;

    @Column(name = "requires_action", nullable = false)
    @Builder.Default
    private Boolean requiresAction = false;

    /**
     * Type of action required.
     * Values: MISSED_IN | MISSED_OUT | WORKED_ON_LEAVE | WORKED_ON_HOLIDAY | WORKED_ON_WEEKOFF
     */
    @Column(name = "action_type", length = 50)
    private String actionType;

    /**
     * True once HR has reviewed and resolved this record.
     */
    @Column(name = "is_resolved", nullable = false)
    @Builder.Default
    private Boolean isResolved = false;

    /**
     * emp_no of the HR/admin who resolved this record.
     */
    @Column(name = "resolved_by", length = 50)
    private String resolvedBy;

    /**
     * Timestamp when this record was resolved.
     */
    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    @OneToMany(mappedBy = "dailySummary", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<EmpAttendRawPunch> punches = new ArrayList<>();
}

