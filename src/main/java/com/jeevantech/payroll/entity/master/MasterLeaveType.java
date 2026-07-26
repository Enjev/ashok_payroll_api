package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "master_leave_type",
       indexes = {
           @Index(name = "idx_leave_type_code", columnList = "leave_code", unique = true),
           @Index(name = "idx_leave_type_active", columnList = "is_active")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterLeaveType extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "leave_type_id")
    private Integer leaveTypeId;

    @Column(name = "leave_code", nullable = false, unique = true, length = 20)
    private String leaveCode;

    @Column(name = "leave_name", nullable = false, length = 100)
    private String leaveName;

    @Column(name = "is_paid", nullable = false)
    @Builder.Default
    private Boolean isPaid = true;

    @Column(name = "yearly_quota", nullable = false)
    @Builder.Default
    private Integer yearlyQuota = 0;

    @Column(name = "is_carry_forward", nullable = false)
    @Builder.Default
    private Boolean isCarryForward = false;

    @Column(name = "max_carry_forward_days")
    @Builder.Default
    private Integer maxCarryForwardDays = 0;

    @Column(name = "is_encashable", nullable = false)
    @Builder.Default
    private Boolean isEncashable = false;

    @Column(name = "max_encash_days")
    @Builder.Default
    private Integer maxEncashDays = 0;

    @Column(name = "max_consecutive_days")
    private Integer maxConsecutiveDays;

    @Column(name = "min_days_notice")
    @Builder.Default
    private Integer minDaysNotice = 0;

    @Column(name = "requires_attachment", nullable = false)
    @Builder.Default
    private Boolean requiresAttachment = false;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;
}

