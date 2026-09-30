package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.List;

@Entity
@Table(name = "master_salary_category",
       indexes = {
           @Index(name = "idx_salary_cat_name", columnList = "category_name"),
           @Index(name = "idx_salary_cat_status", columnList = "status")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterSalaryCategory extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "category_name", nullable = false, length = 100)
    private String categoryName;

    @Column(name = "salary_type")
    private Integer salaryType;

    @Column(name = "working_hours", precision = 5, scale = 2)
    private BigDecimal workingHours;

    @Column(name = "status")
    private Integer status; // 1: Active, 0: Inactive

    /** Whether employees in this category earn overtime on a working day. See OvertimeEligibilityPolicy. */
    @Builder.Default
    @Column(name = "ot_eligible", nullable = false)
    private Boolean otEligible = true;

    @OneToMany(mappedBy = "salaryCategory", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<MasterSalaryStructure> salaryStructures;
}
