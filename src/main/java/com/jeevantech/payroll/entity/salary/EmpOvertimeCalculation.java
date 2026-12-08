package com.jeevantech.payroll.entity.salary;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "emp_overtime_calculation",
       indexes = {
           @Index(name = "idx_emp_ot_calc_comp_ym", columnList = "company_id, calculation_year, calculation_month"),
           @Index(name = "idx_emp_ot_calc_emp_no", columnList = "emp_no"),
           @Index(name = "idx_emp_ot_calc_status", columnList = "status")
       },
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_emp_ot_calc_emp_year_month", columnNames = {"emp_no", "calculation_year", "calculation_month"})
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpOvertimeCalculation extends BaseAuditEntity {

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

    @Column(name = "calculation_month", nullable = false)
    private Integer calculationMonth;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "salary_category_id", referencedColumnName = "id")
    private MasterSalaryCategory salaryCategory;

    @Column(name = "salary_category_name", length = 100)
    private String salaryCategoryName;

    @Column(name = "salary_type", length = 50)
    private String salaryType;

    @Column(name = "base_salary", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal baseSalary = BigDecimal.ZERO;

    @Column(name = "daily_salary", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal dailySalary = BigDecimal.ZERO;

    @Column(name = "working_hours_per_day", precision = 5, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal workingHoursPerDay = BigDecimal.valueOf(8.00);

    @Column(name = "hourly_salary", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal hourlySalary = BigDecimal.ZERO;

    @Column(name = "overtime_minutes", nullable = false)
    @Builder.Default
    private Integer overtimeMinutes = 0;

    @Column(name = "overtime_hours", precision = 8, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal overtimeHours = BigDecimal.ZERO;

    @Column(name = "rate_multiplier", length = 10, nullable = false)
    @Builder.Default
    private String rateMultiplier = "1X";

    @Column(name = "multiplier_value", precision = 3, scale = 1, nullable = false)
    @Builder.Default
    private BigDecimal multiplierValue = BigDecimal.ONE;

    @Column(name = "overtime_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal overtimeAmount = BigDecimal.ZERO;

    @Column(name = "paid_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal paidAmount = BigDecimal.ZERO;

    @Column(name = "status", length = 30, nullable = false)
    @Builder.Default
    private String status = "PENDING";

    @Column(name = "is_saved", nullable = false)
    @Builder.Default
    private Boolean isSaved = false;

    /** Taken off this month's overtime list by Delete. */
    @Column(name = "is_removed", nullable = false)
    @Builder.Default
    private Boolean isRemoved = false;

    @Column(name = "calculation_date")
    private LocalDateTime calculationDate;

    @Column(name = "remarks", length = 500)
    private String remarks;
}