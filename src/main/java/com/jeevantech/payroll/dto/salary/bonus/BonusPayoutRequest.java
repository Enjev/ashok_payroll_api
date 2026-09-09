package com.jeevantech.payroll.dto.salary.bonus;

import jakarta.validation.constraints.NotEmpty;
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
public class BonusPayoutRequest {

    @NotNull(message = "Calculation Year is required")
    private Integer calculationYear;

    private Integer companyId;

    @NotEmpty(message = "At least one employee must be selected")
    private List<String> empNos;
}