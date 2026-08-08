package com.jeevantech.payroll.dto.master;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FoodDeductionDTO {
    private Integer id;

    @NotBlank(message = "Rule name is required")
    private String ruleName;

    private String salaryCategory;
    private Integer accommodationProvided;

    @NotNull(message = "Deduction amount per day is required")
    @DecimalMin(value = "0", message = "Deduction amount cannot be negative")
    private BigDecimal deductionAmountPerDay;

    private Integer deductOnLeave;
    private Integer deductOnAbsent;
    private Integer status;
}
