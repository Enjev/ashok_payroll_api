package com.jeevantech.payroll.dto.request.salary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.util.List;

@Data
public class PayrollRunRequest {

    @NotBlank(message = "Pay month is required")
    @Pattern(regexp = "^\\d{4}-(0[1-9]|1[0-2])$", message = "Pay month must be in YYYY-MM format")
    private String payMonth;

    @NotEmpty(message = "Employee IDs list cannot be empty")
    private List<String> empIds;
    
    private String runType = "FULL_RUN";
    
    private String remarks;
}
