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

    @NotNull(message = "Salary Category ID is required")
    private Integer salaryCategoryId;
    private String salaryCategoryName;

    private Integer variableType;

    @NotNull(message = "Variable ID is required")
    private Integer variableId;
    private String variableName;
    private Integer accommodationProvided;

    @NotNull(message = "Deduction amount per day is required")
    @DecimalMin(value = "0", message = "Deduction amount cannot be negative")
    private BigDecimal deductionAmountPerDay;

    @com.fasterxml.jackson.annotation.JsonAlias({"deductOnLeave"})
    private Integer deductOnPresent;
    private Integer deductOnAbsent;
    private Integer status;
}
