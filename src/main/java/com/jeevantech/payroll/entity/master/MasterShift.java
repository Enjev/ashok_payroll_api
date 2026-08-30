package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.DayOfWeek;
import java.time.LocalTime;

@Entity
@Table(name = "master_shift",
       indexes = {
           @Index(name = "idx_shift_code", columnList = "shift_code", unique = true),
           @Index(name = "idx_shift_active", columnList = "is_active")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterShift extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Integer shiftId;

    @Column(name = "shift_code", nullable = false, unique = true, length = 20)
    private String shiftCode;

    @Column(name = "shift_name", nullable = false, length = 100)
    private String shiftName;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    /**
     * Grace time for late entry - employee marked late only after this time.
     * Should be >= startTime. If null, startTime is used for late entry check.
     */
    @Column(name = "grace_in_time")
    private LocalTime graceInTime;

    /**
     * Grace time for early exit - employee marked early exit only before this time.
     * Should be <= endTime. If null, endTime is used for early exit check.
     */
    @Column(name = "grace_out_time")
    private LocalTime graceOutTime;

    /**
     * Expected work duration in minutes (useful for attendance calculation).
     */
    @Column(name = "work_duration_mins")
    private Integer workDurationMins;

    /**
     * Break duration in minutes (useful for attendance calculation).
     */
    @Column(name = "break_duration_mins")
    @Builder.Default
    private Integer breakDurationMins = 0;

    /**
     * How many minutes BEFORE shift startTime an employee is allowed to punch IN.
     * If null, no early punch-in restriction is enforced.
     */
    @Column(name = "early_in_mins")
    private Integer earlyInMins;

    /**
     * How many minutes AFTER shift endTime an employee is allowed to punch OUT.
     * If null, no late punch-out restriction is enforced.
     */
    @Column(name = "late_out_mins")
    private Integer lateOutMins;

    @Column(name = "status")
    private Integer status;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    /**
     * True if the shift ends on the next calendar day (e.g., 10 PM to 6 AM).
     */
    @Column(name = "is_next_day", nullable = false)
    @Builder.Default
    private Boolean isNextDay = false;

    // ==================== Rotation ====================

    /**
     * True if employees on this shift move to another shift on {@link #rotationWeekday}.
     * False means a fixed shift (the General shifts) whose people never move.
     */
    @Column(name = "is_rotational", nullable = false)
    @Builder.Default
    private Boolean isRotational = false;

    /**
     * The weekday the handover runs on. Every rotational shift must carry the same value —
     * staggered handovers would land two crews on one shift and leave another unstaffed.
     * Null when {@link #isRotational} is false.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "rotation_weekday", length = 9)
    private DayOfWeek rotationWeekday;

    /**
     * The shift an employee on this shift moves to on the rotation weekday.
     * <p>Held as a raw id rather than a {@code @ManyToOne} self-reference on purpose: the
     * rotation loop is walked in full on every validation, and a lazy self-association would
     * turn that walk into a chain of proxy loads (plus a cycle for Jackson to trip over).
     * <p>Null while the loop is still being built — rotation simply does not run until it closes.
     */
    @Column(name = "passes_on_to_shift_id")
    private Integer passesOnToShiftId;

}
