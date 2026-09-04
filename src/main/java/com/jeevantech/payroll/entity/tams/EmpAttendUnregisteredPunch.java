package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Entity for staging raw punches from unregistered or unenrolled employees.
 * When an employee is subsequently added to the system, pending punches are reconciled.
 */
@Entity
@Table(name = "emp_attend_unregistered_punch",
       indexes = {
           @Index(name = "idx_unreg_punch_code", columnList = "employee_code"),
           @Index(name = "idx_unreg_punch_time", columnList = "punch_time"),
           @Index(name = "idx_unreg_punch_status", columnList = "status")
       },
       uniqueConstraints = {
           @UniqueConstraint(name = "uq_unreg_punch_event", columnNames = {"employee_code", "device_serial", "punch_time"})
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpAttendUnregisteredPunch {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "employee_code", nullable = false, length = 50)
    private String employeeCode;

    @Column(name = "device_serial", nullable = false, length = 100)
    @Builder.Default
    private String deviceSerial = "UNKNOWN";

    @Column(name = "device_id", length = 100)
    private String deviceId;

    @Column(name = "punch_time", nullable = false)
    private LocalDateTime punchTime;

    @Column(name = "punch_direction", nullable = false, length = 10)
    private String punchDirection; // IN, OUT

    @Column(name = "punch_type", length = 20)
    private String punchType; // 0, 1, IN, OUT, etc.

    @Column(name = "punch_source", length = 20)
    @Builder.Default
    private String punchSource = "ESSL_UNREGISTERED";

    @Column(name = "status", nullable = false, length = 30)
    @Builder.Default
    private String status = "PENDING"; // PENDING, RESOLVED, IGNORED

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resolved_emp_no")
    private EmpMaster resolvedEmployee;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    @Column(name = "resolved_by", length = 100)
    private String resolvedBy;

    @Column(name = "notes", length = 255)
    private String notes;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        if (this.status == null) {
            this.status = "PENDING";
        }
        if (this.deviceSerial == null || this.deviceSerial.isBlank()) {
            this.deviceSerial = "UNKNOWN";
        }
        if (this.deviceId == null || this.deviceId.isBlank()) {
            this.deviceId = "eSSL-" + this.deviceSerial;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
