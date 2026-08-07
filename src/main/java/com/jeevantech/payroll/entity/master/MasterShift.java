package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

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

}
