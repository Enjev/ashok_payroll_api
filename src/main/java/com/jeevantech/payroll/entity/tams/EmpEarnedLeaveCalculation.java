package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "emp_earned_leave_calculation",
       indexes = {
           @Index(name = "idx_el_calc_year", columnList = "calculation_year"),
           @Index(name = "idx_el_calc_emp_no", columnList = "emp_no")
       },
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_el_calc_emp_year", columnNames = {"emp_no", "calculation_year"})
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpEarnedLeaveCalculation extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no", nullable = false)
    private EmpMaster employee;

    @Column(name = "calculation_year", nullable = false)
    private Integer calculationYear;

    @Column(name = "total_working_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal totalWorkingDays = BigDecimal.ZERO;

    @Column(name = "calendar_year_working_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal calendarYearWorkingDays = BigDecimal.ZERO;

    @Column(name = "eligible_months_count", nullable = false)
    @Builder.Default
    private Integer eligibleMonthsCount = 0;

    @Column(name = "opening_remaining_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal openingRemainingDays = BigDecimal.ZERO;

    @Column(name = "total_eligible_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal totalEligibleDays = BigDecimal.ZERO;

    @Column(name = "el_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal elDays = BigDecimal.ZERO;

    @Column(name = "remaining_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal remainingDays = BigDecimal.ZERO;

    @Column(name = "el_taken_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal elTakenDays = BigDecimal.ZERO;

    @Column(name = "el_available_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal elAvailableDays = BigDecimal.ZERO;

    @Column(name = "el_paid_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal elPaidDays = BigDecimal.ZERO;

    @Column(name = "el_balance_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal elBalanceDays = BigDecimal.ZERO;

    @Column(name = "salary_rate", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal salaryRate = BigDecimal.ZERO;

    @Column(name = "el_paid_amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal elPaidAmount = BigDecimal.ZERO;

        @Column(name = "is_manually_edited")
    @Builder.Default
    private Boolean isManuallyEdited = false;

    @Column(name = "is_paid", nullable = false)
    @Builder.Default
    private Boolean isPaid = false;

    @Column(name = "calculation_date")
    private LocalDateTime calculationDate;

    @Column(name = "remarks", length = 500)
    private String remarks;
}
