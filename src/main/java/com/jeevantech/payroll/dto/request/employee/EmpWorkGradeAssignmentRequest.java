package com.jeevantech.payroll.dto.request.employee;

import lombok.Data;
import java.time.LocalDate;
import java.math.BigDecimal;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

@Data
public class EmpWorkGradeAssignmentRequest {
    @NotBlank(message = "Employee number is required")
    private String empNo;
    
    @NotNull(message = "Work grade ID is required")
    private Integer workGradeId;
    
    @NotNull(message = "Effective date is required")
    private LocalDate effectiveDate;
    
    @NotBlank(message = "Status is required")
    private String status;

    private String skill;

    private java.util.List<Integer> additionalWorkGradeIds;
    
    private BigDecimal incrementSalary;
}
