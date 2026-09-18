package com.jeevantech.payroll.dto.salary.overtime;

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
public class OvertimeCalculationRequest {
    @NotNull(message = "Company ID is required")
    private Integer companyId;

    @NotNull(message = "Year is required")
    private Integer calculationYear;

    @NotNull(message = "Month is required")
    private Integer calculationMonth;

    private List<String> empNos;
    private String rateMultiplierOverride;
}