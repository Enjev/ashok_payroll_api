package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "master_travel_deduction",
       indexes = {
           @Index(name = "idx_travel_deduction_status", columnList = "status"),
           @Index(name = "idx_travel_deduction_category", columnList = "salary_category_id"),
           @Index(name = "idx_travel_deduction_variable", columnList = "variable_id")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterTravelDeduction extends BaseAuditEntity {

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

    @Column(name = "km_range_from", precision = 10, scale = 2)
    private BigDecimal kmRangeFrom;

    @Column(name = "km_range_to", precision = 10, scale = 2)
    private BigDecimal kmRangeTo;

    @Column(name = "distance_type", length = 50)
    private String distanceType;

    @Column(name = "status")
    private Integer status; // 1: Active, 0: Inactive
}
