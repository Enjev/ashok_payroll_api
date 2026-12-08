package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Entity
@Table(name = "emp_permission", indexes = {
        @Index(name = "idx_perm_emp", columnList = "emp_no"),
        @Index(name = "idx_perm_date", columnList = "req_date"),
        @Index(name = "idx_perm_status", columnList = "status"),
        @Index(name = "idx_perm_approver", columnList = "approver_emp_no"),
        @Index(name = "idx_perm_type", columnList = "req_type")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpPermission extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "perm_id")
    private Long permId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false)
    private EmpMaster employee;

    @Column(name = "req_type", nullable = false, length = 20)
    private String reqType; // PERMISSION, ON_DUTY

    @Column(name = "req_date", nullable = false)
    private LocalDate reqDate;

    @Column(name = "from_time", nullable = false)
    private LocalTime fromTime;

    @Column(name = "to_time", nullable = false)
    private LocalTime toTime;

    @Column(name = "duration_mins", nullable = false)
    private Integer durationMins;

    @Column(name = "client_name", length = 255)
    private String clientName; // For ON_DUTY

    @Column(name = "client_location", length = 255)
    private String clientLocation; // For ON_DUTY

    @Column(name = "alternate_emp_name", length = 100)
    private String alternateEmpName;

    @Column(name = "reason", columnDefinition = "TEXT")
    private String reason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approver_emp_no")
    private EmpMaster approver;

    @Column(name = "decided_by_support", length = 200)
    private String decidedBySupport;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private String status = "PENDING"; // PENDING, APPROVED, REJECTED, WITHDRAWN

    @Column(name = "comments", columnDefinition = "TEXT")
    private String comments;
}
