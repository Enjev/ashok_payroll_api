package com.jeevantech.payroll.dto.request.master;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class JobDetailRequest {
    @NotBlank(message = "Job Detail Name is required")
    private String jobDetailName;
    private String description;
    private Integer isActive = 1;
}
