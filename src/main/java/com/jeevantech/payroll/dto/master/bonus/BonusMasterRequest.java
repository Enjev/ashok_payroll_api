package com.jeevantech.payroll.dto.master.bonus;

import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BonusMasterRequest {

    @NotNull(message = "Branch is required")
    private Integer branchId;

    @NotNull(message = "Salary Category is required")
    private Integer salaryCategoryId;

    @NotBlank(message = "From Month is required")
    private String fromMonth;

    @NotBlank(message = "To Month is required")
    private String toMonth;

    @NotNull(message = "Bonus Percentage is required")
    @DecimalMin(value = "0.00", message = "Bonus Percentage cannot be negative")
    @DecimalMax(value = "100.00", message = "Bonus Percentage cannot exceed 100%")
    private BigDecimal bonusPercentage;

    @NotNull(message = "Ex-Gratia Percentage is required")
    @DecimalMin(value = "0.00", message = "Ex-Gratia Percentage cannot be negative")
    @DecimalMax(value = "100.00", message = "Ex-Gratia Percentage cannot exceed 100%")
    private BigDecimal exGratia;
}