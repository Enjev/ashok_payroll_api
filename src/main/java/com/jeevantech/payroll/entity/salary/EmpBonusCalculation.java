package com.jeevantech.payroll.entity.salary;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.BonusMaster;
import com.jeevantech.payroll.entity.master.MasterCompany;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "emp_bonus_calculation",
       indexes = {
           @Index(name = "idx_emp_bonus_year_comp", columnList = "company_id, calculation_year"),
           @Index(name = "idx_emp_bonus_emp_no", columnList = "emp_no"),
           @Index(name = "idx_emp_bonus_status", columnList = "status")
       },
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_emp_bonus_emp_company_year", columnNames = {"emp_no", "company_id", "calculation_year"})
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpBonusCalculation extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no", nullable = false)
    private EmpMaster employee;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "company_id", referencedColumnName = "company_id", nullable = false)
    private MasterCompany company;

    @Column(name = "calculation_year", nullable = false)
    private Integer calculationYear;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "bonus_master_id", referencedColumnName = "id")
    private BonusMaster bonusMaster;

    @Column(name = "from_month", length = 20, nullable = false)
    private String fromMonth;

    @Column(name = "to_month", length = 20, nullable = false)
    private String toMonth;

    @Column(name = "opening_earning_salary", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal openingEarningSalary = BigDecimal.ZERO;

    @Column(name = "month_1_name", length = 20)
    private String month1Name;

    @Column(name = "month_1_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal month1Amount = BigDecimal.ZERO;

    @Column(name = "month_2_name", length = 20)
    private String month2Name;

    @Column(name = "month_2_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal month2Amount = BigDecimal.ZERO;

    @Column(name = "month_3_name", length = 20)
    private String month3Name;

    @Column(name = "month_3_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal month3Amount = BigDecimal.ZERO;

    @Column(name = "month_4_name", length = 20)
    private String month4Name;

    @Column(name = "month_4_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal month4Amount = BigDecimal.ZERO;

    @Column(name = "month_5_name", length = 20)
    private String month5Name;

    @Column(name = "month_5_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal month5Amount = BigDecimal.ZERO;

    @Column(name = "month_6_name", length = 20)
    private String month6Name;

    @Column(name = "month_6_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal month6Amount = BigDecimal.ZERO;

    @Column(name = "month_7_name", length = 20)
    private String month7Name;

    @Column(name = "month_7_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal month7Amount = BigDecimal.ZERO;

    @Column(name = "month_8_name", length = 20)
    private String month8Name;

    @Column(name = "month_8_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal month8Amount = BigDecimal.ZERO;

    @Column(name = "month_9_name", length = 20)
    private String month9Name;

    @Column(name = "month_9_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal month9Amount = BigDecimal.ZERO;

    @Column(name = "month_10_name", length = 20)
    private String month10Name;

    @Column(name = "month_10_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal month10Amount = BigDecimal.ZERO;

    @Column(name = "month_11_name", length = 20)
    private String month11Name;

    @Column(name = "month_11_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal month11Amount = BigDecimal.ZERO;

    @Column(name = "month_12_name", length = 20)
    private String month12Name;

    @Column(name = "month_12_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal month12Amount = BigDecimal.ZERO;

    @Column(name = "total_earning_salary", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal totalEarningSalary = BigDecimal.ZERO;

    @Column(name = "total_worked_days", precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal totalWorkedDays = BigDecimal.ZERO;

    @Column(name = "bonus_percentage", precision = 5, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal bonusPercentage = BigDecimal.ZERO;

    @Column(name = "ex_gratia_percentage", precision = 5, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal exGratiaPercentage = BigDecimal.ZERO;

    @Column(name = "bonus_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal bonusAmount = BigDecimal.ZERO;

    @Column(name = "ex_gratia_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal exGratiaAmount = BigDecimal.ZERO;

    @Column(name = "paid_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal paidAmount = BigDecimal.ZERO;

    @Column(name = "status", length = 30, nullable = false)
    @Builder.Default
    private String status = "PENDING";

    @Column(name = "is_paid", nullable = false)
    @Builder.Default
    private Boolean isPaid = false;

    @Column(name = "calculation_date")
    private LocalDateTime calculationDate;

    @Column(name = "is_manually_edited", nullable = false)
    @Builder.Default
    private Boolean isManuallyEdited = false;

    @Column(name = "remarks", length = 500)
    private String remarks;
}
