package com.jeevantech.payroll.dto.request.salary;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SalaryAssignmentUpdateRequest {

    @NotNull
    private Integer salaryCategoryId;

    @NotNull
    private LocalDate effectiveDate;

    @NotNull
    private BigDecimal basicSalary;

    private BigDecimal incrementAmount;

    @Builder.Default
    private Boolean isPercentageMode = true;

    @Valid
    @NotNull
    private List<SalaryAssignmentVariableRequest> variableAssignments;
}
