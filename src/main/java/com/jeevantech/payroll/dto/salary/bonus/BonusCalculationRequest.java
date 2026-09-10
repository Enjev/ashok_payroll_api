package com.jeevantech.payroll.dto.salary.bonus;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BonusCalculationRequest {

    @NotNull(message = "Company ID is required")
    private Integer companyId;

    @NotNull(message = "Calculation Year is required")
    private Integer calculationYear;

    private List<String> empNos;
}