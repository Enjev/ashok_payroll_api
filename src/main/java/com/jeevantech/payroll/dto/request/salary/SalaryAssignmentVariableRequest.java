package com.jeevantech.payroll.dto.request.salary;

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
public class SalaryAssignmentVariableRequest {

    @NotNull
    private Integer variableId;

    @NotBlank
    private String variableName;

    @NotNull
    private BigDecimal calculatedAmount;
}
