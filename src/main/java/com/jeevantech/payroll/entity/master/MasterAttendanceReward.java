package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "master_attendance_reward",
       indexes = {
           @Index(name = "idx_att_reward_status", columnList = "status")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterAttendanceReward extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "description", nullable = false, length = 255)
    private String description;

    @Column(name = "min_leaves", nullable = false, precision = 5, scale = 2)
    private BigDecimal minLeaves;

    @Column(name = "max_leaves", nullable = false, precision = 5, scale = 2)
    private BigDecimal maxLeaves;

    @Column(name = "reward_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal rewardAmount;

    @Column(name = "status")
    private Integer status; // 1: Active, 0: Inactive
}
