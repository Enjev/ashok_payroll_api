package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "master_rate_multiplier",
       indexes = {
           @Index(name = "idx_rate_multiplier_cat", columnList = "salary_category"),
           @Index(name = "idx_rate_multiplier_status", columnList = "status")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterRateMultiplier extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "salary_category", nullable = false, length = 50)
    private String salaryCategory;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "salary_category_id")
    private MasterSalaryCategory masterSalaryCategory;

    @Column(name = "multiplier", nullable = false, length = 20)
    private String multiplier;

    @Column(name = "status")
    private Integer status; // 1: Active, 0: Inactive
}
