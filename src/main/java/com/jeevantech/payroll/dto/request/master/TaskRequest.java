package com.jeevantech.payroll.dto.request.master;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class TaskRequest {
    @NotBlank(message = "Task name is required")
    @Size(max = 100, message = "Task name cannot exceed 100 characters")
    private String taskName;

    @NotNull(message = "Minimum persons is required")
    @Min(value = 1, message = "Minimum persons must be at least 1")
    private Integer minPersons;

    @NotNull(message = "Maximum persons is required")
    @Min(value = 1, message = "Maximum persons must be at least 1")
    private Integer maxPersons;

    @NotNull(message = "Division is required")
    private Long divisionId;

    @NotNull(message = "Department is required")
    private Long departmentId;

    private Integer isActive;
}
