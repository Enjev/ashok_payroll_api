package com.jeevantech.payroll.dto.request.master;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class WorkGradeRequest {
    @NotBlank(message = "Grade is required")
    private String grade;
    private Long divisionId;
    private Long departmentId;
    private List<Long> workCapacityId;
    private List<Long> jobDetailId;
    private BigDecimal efficiency;
    private BigDecimal salary;
    private Integer isActive = 1;
}
