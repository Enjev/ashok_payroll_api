package com.jeevantech.payroll.dto.request.master;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class WorkGradeRequest {
    @NotBlank(message = "Grade is required")
    private String grade;
    @NotNull(message = "Division is required")
    private Long divisionId;
    @NotNull(message = "Department is required")
    private Long departmentId;
    @NotEmpty(message = "At least one work capacity is required")
    private List<@NotNull(message = "Work capacity id must not be null") Long> workCapacityId;
    @NotEmpty(message = "At least one job detail is required")
    private List<@NotNull(message = "Job detail id must not be null") Long> jobDetailId;
    @DecimalMin(value = "0", message = "Efficiency must be between 0 and 100")
    @DecimalMax(value = "100", message = "Efficiency must be between 0 and 100")
    private BigDecimal efficiency;
    @DecimalMin(value = "0", message = "Salary must not be negative")
    private BigDecimal salary;
    private Integer isActive = 1;
}
