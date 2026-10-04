package com.jeevantech.payroll.dto.request.salary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.util.List;

@Data
public class SalaryCalculationRequest {

    @NotEmpty(message = "Employee IDs list cannot be empty")
    private List<String> empIds;

    @NotBlank(message = "Pay month is required (e.g., 2023-10)")
    @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$",
             message = "payMonth must be in YYYY-MM format with a valid month (e.g., 2024-03)")
    private String payMonth;
}
