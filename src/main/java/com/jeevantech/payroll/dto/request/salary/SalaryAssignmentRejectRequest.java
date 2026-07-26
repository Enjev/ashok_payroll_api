package com.jeevantech.payroll.dto.request.salary;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class SalaryAssignmentRejectRequest {
    @NotBlank(message = "Rejection reason is required")
    private String rejectionReason;
}
