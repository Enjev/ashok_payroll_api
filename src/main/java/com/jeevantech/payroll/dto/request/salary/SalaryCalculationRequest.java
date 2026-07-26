package com.jeevantech.payroll.dto.request.salary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.util.List;

@Data
public class SalaryCalculationRequest {
    
    @NotEmpty(message = "Employee IDs list cannot be empty")
    private List<String> empIds;
    
    @NotBlank(message = "Pay month is required (e.g., 2023-10)")
    private String payMonth;
}
