package com.jeevantech.payroll.dto.request.master;

import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * DTO for Benefits Norms Create/Update Request
 * 
 * Validation Rules:
 * - benefitName: Required, 1-100 characters
 * - minimumLimit: Required, >= 0
 * - ceilingLimit: Required, > minimumLimit
 * - Contribution fields: Required, 0-100 percentage
 * - effectiveFrom: Required, not null date
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BenefitsNormsRequest {

    /**
     * ID for UPDATE operations only
     * Leave null for CREATE operations
     */
    private Long id;

    @NotBlank(message = "Benefit name is required")
    @Size(min = 1, max = 100, message = "Benefit name must be between 1 and 100 characters")
    private String benefitName;

    @NotNull(message = "Minimum limit is required")
    @DecimalMin(value = "0", inclusive = true, message = "Minimum limit must be >= 0")
    private BigDecimal minimumLimit;

    @NotNull(message = "Ceiling limit is required")
    @DecimalMin(value = "0", inclusive = true, message = "Ceiling limit must be >= 0")
    private BigDecimal ceilingLimit;

    @NotNull(message = "Employee contribution is required")
    @DecimalMin(value = "0", message = "Employee contribution must be >= 0")
    @DecimalMax(value = "100", message = "Employee contribution must be <= 100")
    private BigDecimal employeeContribution;

    @NotNull(message = "Employer contribution is required")
    @DecimalMin(value = "0", message = "Employer contribution must be >= 0")
    @DecimalMax(value = "100", message = "Employer contribution must be <= 100")
    private BigDecimal employerContribution;

    @NotNull(message = "Employer EPS is required")
    @DecimalMin(value = "0", message = "Employer EPS must be >= 0")
    @DecimalMax(value = "100", message = "Employer EPS must be <= 100")
    private BigDecimal employerEPS;

    @NotNull(message = "EPF Admin is required")
    @DecimalMin(value = "0", message = "EPF Admin must be >= 0")
    @DecimalMax(value = "100", message = "EPF Admin must be <= 100")
    private BigDecimal epfAdmin;

    @NotNull(message = "EDLI is required")
    @DecimalMin(value = "0", message = "EDLI must be >= 0")
    @DecimalMax(value = "100", message = "EDLI must be <= 100")
    private BigDecimal edli;

    @NotNull(message = "EDLI Admin is required")
    @DecimalMin(value = "0", message = "EDLI Admin must be >= 0")
    @DecimalMax(value = "100", message = "EDLI Admin must be <= 100")
    private BigDecimal edliAdmin;

    @NotNull(message = "Effective from date is required")
    // Any date is accepted, including a past one: HR records a rate change (for example a PF
    // ceiling revision) with the date the law made it effective. Payroll then applies the previous
    // norms to the days before this date and these norms from this date onward.
    private LocalDate effectiveFrom;
}
