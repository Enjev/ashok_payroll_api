package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "bonus_master",
       indexes = {
           @Index(name = "idx_bonus_master_branch", columnList = "branch_id"),
           @Index(name = "idx_bonus_master_category", columnList = "salary_category_id")
       },
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_bonus_master_branch_category_period", columnNames = {"branch_id", "salary_category_id", "from_month"})
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BonusMaster extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "branch_id", referencedColumnName = "branch_id", nullable = false)
    private MasterBranch branch;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "salary_category_id", referencedColumnName = "id", nullable = false)
    private MasterSalaryCategory salaryCategory;

    @Column(name = "from_month", length = 20, nullable = false)
    private String fromMonth;

    @Column(name = "to_month", length = 20, nullable = false)
    private String toMonth;

    @Column(name = "bonus_percentage", precision = 5, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal bonusPercentage = BigDecimal.ZERO;

    @Column(name = "ex_gratia", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal exGratia = BigDecimal.ZERO;
}