package com.jeevantech.payroll.dto.salary.bonus;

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
public class UpdateOpeningSalaryRequest {

    @NotNull(message = "Opening Earning Salary is required")
    @DecimalMin(value = "0.00", message = "Opening Earning Salary cannot be negative")
    private BigDecimal openingEarningSalary;

    private String remarks;
}