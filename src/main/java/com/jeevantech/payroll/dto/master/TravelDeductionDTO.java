package com.jeevantech.payroll.dto.master;

import jakarta.validation.constraints.DecimalMin;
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
public class TravelDeductionDTO {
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
    @DecimalMin(value = "0", inclusive = false, message = "Deduction amount must be greater than zero")
    private BigDecimal deductionAmountPerDay;

    private BigDecimal kmRangeFrom;
    private BigDecimal kmRangeTo;
    private String distanceType;
    private Integer status;
}
