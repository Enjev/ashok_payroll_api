package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "master_salary_structure",
       indexes = {
           @Index(name = "idx_salary_struct_category", columnList = "salary_category_id"),
           @Index(name = "idx_salary_struct_variable", columnList = "variable_id")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterSalaryStructure extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "salary_category_id", nullable = false)
    private MasterSalaryCategory salaryCategory;

    @com.fasterxml.jackson.annotation.JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "variable_id", nullable = false)
    private MasterVariable variable;

    @Column(name = "value", nullable = false, precision = 10, scale = 2)
    private BigDecimal value;

    @Column(name = "value_type", length = 10)
    private String valueType;
}
