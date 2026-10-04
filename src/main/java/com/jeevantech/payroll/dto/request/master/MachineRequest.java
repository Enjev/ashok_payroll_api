package com.jeevantech.payroll.dto.request.master;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class MachineRequest {
    @NotBlank(message = "Machine name is required")
    @jakarta.validation.constraints.Size(max = 100, message = "Machine name cannot exceed 100 characters")
    private String machineName;
    
    @NotNull(message = "Division ID is required")
    private Long divisionId;
    
    @NotNull(message = "Department ID is required")
    private Long departmentId;
    
    private Integer isActive;
}
