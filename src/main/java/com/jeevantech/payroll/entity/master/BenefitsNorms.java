package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Benefits Norms Entity - Stores PF & ESI contribution settings
 * 
 * One-time master settings for benefits norms including:
 * - Salary limits (minimum, ceiling)
 * - Contribution percentages (employee, employer, EPS, admin, EDLI)
 * 
 * Extends BaseAuditEntity for automatic audit tracking:
 * - created_by, created_date_time (immutable)
 * - updated_by, updated_date_time (auto-updated on save)
 */
@Entity
@Table(name = "master_benefits_norms",
        indexes = {
                @Index(name = "idx_bn_benefit_name", columnList = "benefit_name"),
                @Index(name = "idx_bn_effective_from", columnList = "effective_from"),
                @Index(name = "idx_bn_status", columnList = "status")
        },
        uniqueConstraints = @UniqueConstraint(name = "uk_bn_benefit_name", columnNames = "benefit_name"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BenefitsNorms extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Name of the benefit (e.g., "PF", "ESI")
     * Unique identifier for benefit type
     */
    @Column(name = "benefit_name", nullable = false, unique = true, length = 100)
    private String benefitName;

    /**
     * Minimum salary limit for the benefit to apply
     * Precision: 12 digits, 2 decimal places
     */
    @Column(name = "minimum_limit", nullable = false, precision = 12, scale = 2)
    private BigDecimal minimumLimit;

    /**
     * Maximum/Ceiling salary limit for benefit calculation
     * Precision: 12 digits, 2 decimal places
     */
    @Column(name = "ceiling_limit", nullable = false, precision = 12, scale = 2)
    private BigDecimal ceilingLimit;

    /**
     * Employee's contribution percentage
     * Typical: 12% for PF
     * Precision: 5 digits, 2 decimal places
     */
    @Column(name = "employee_contribution", nullable = false, precision = 5, scale = 2)
    private BigDecimal employeeContribution;

    /**
     * Employer's contribution percentage
     * Typical: 13.67% for PF
     * Precision: 5 digits, 2 decimal places
     */
    @Column(name = "employer_contribution", nullable = false, precision = 5, scale = 2)
    private BigDecimal employerContribution;

    /**
     * Employer's EPS (Employee Provident Scheme) percentage
     * Typical: 8.33% for PF
     * Precision: 5 digits, 2 decimal places
     */
    @Column(name = "employer_eps", nullable = false, precision = 5, scale = 2)
    private BigDecimal employerEPS;

    /**
     * EPF (Employees' Provident Fund) Admin charge percentage
     * Typical: 0.58% for PF
     * Precision: 5 digits, 2 decimal places
     */
    @Column(name = "epf_admin", nullable = false, precision = 5, scale = 2)
    private BigDecimal epfAdmin;

    /**
     * EDLI (Employees' Deposit Linked Insurance) percentage
     * Typical: 0.50%
     * Precision: 5 digits, 2 decimal places
     */
    @Column(name = "edli", nullable = false, precision = 5, scale = 2)
    private BigDecimal edli;

    /**
     * EDLI Admin charge percentage
     * Typical: 0.01%
     * Precision: 5 digits, 2 decimal places
     */
    @Column(name = "edli_admin", nullable = false, precision = 5, scale = 2)
    private BigDecimal edliAdmin;

    /**
     * Date from which these norms become effective
     * Used for payroll calculations on/after this date
     */
    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    /**
     * Status: 1 = Active, 0 = Inactive
     * Determines if these norms are currently applicable
     */
    @Column(name = "status", nullable = false)
    @Builder.Default
    private Integer status = 1;
}
