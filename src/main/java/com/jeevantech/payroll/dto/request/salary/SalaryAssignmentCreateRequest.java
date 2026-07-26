package com.jeevantech.payroll.dto.request.salary;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SalaryAssignmentCreateRequest {

    @NotBlank
    private String empNo;

    @NotNull
    private BigDecimal basicSalary;

    @NotNull
    private Integer categoryId;

    private BigDecimal incrementAmount;

    private String effectiveDate;

    @Builder.Default
    private Boolean isPercentageMode = true;

    @Valid
    @NotNull
    private List<SalaryAssignmentVariableRequest> variableAssignments;
}
