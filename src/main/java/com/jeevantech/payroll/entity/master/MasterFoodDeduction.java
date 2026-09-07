package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "master_food_deduction",
       indexes = {
           @Index(name = "idx_food_deduction_status", columnList = "status"),
           @Index(name = "idx_food_deduction_category", columnList = "salary_category_id")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterFoodDeduction extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "salary_category_id")
    private MasterSalaryCategory salaryCategory;

    @Column(name = "variable_type")
    private Integer variableType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "variable_id")
    private MasterVariable variable;

    @Column(name = "accommodation_provided", nullable = false)
    private Integer accommodationProvided;

    @Column(name = "deduction_amount_per_day", nullable = false, precision = 10, scale = 2)
    private BigDecimal deductionAmountPerDay;

    @Column(name = "deduct_on_present", nullable = false)
    private Integer deductOnPresent;

    @Column(name = "deduct_on_absent", nullable = false)
    private Integer deductOnAbsent;

    @Column(name = "status")
    private Integer status; // 1: Active, 0: Inactive
}
