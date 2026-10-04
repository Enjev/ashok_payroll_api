package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * One row per direct punch overwrite: who replaced which employee-day, with what, and why.
 * Append-only; see migration V2_141.
 */
@Entity
@Table(name = "attendance_punch_overwrite_audit",
       indexes = {
               @Index(name = "idx_punch_overwrite_audit_emp_date", columnList = "emp_no, attend_date"),
               @Index(name = "idx_punch_overwrite_audit_at", columnList = "action_at")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PunchOverwriteAudit extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "emp_no", nullable = false, length = 50)
    private String empNo;

    @Column(name = "attend_date", nullable = false)
    private LocalDate attendDate;

    @Column(name = "actor_username", length = 100)
    private String actorUsername;

    @Column(name = "actor_emp_no", length = 50)
    private String actorEmpNo;

    @Column(name = "action_at", nullable = false)
    private LocalDateTime actionAt;

    @Column(name = "reason", nullable = false, length = 500)
    private String reason;

    /** JSON array of the punches that were removed (time, direction, source, device). */
    @Column(name = "old_punches", columnDefinition = "TEXT")
    private String oldPunches;

    @Column(name = "old_punch_count", nullable = false)
    private Integer oldPunchCount;

    @Column(name = "new_in_time")
    private LocalTime newInTime;

    @Column(name = "new_out_time")
    private LocalTime newOutTime;
}
