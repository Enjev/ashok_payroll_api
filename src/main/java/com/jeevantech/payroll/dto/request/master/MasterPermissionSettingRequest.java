package com.jeevantech.payroll.dto.request.master;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class MasterPermissionSettingRequest {

    @NotNull(message = "Salary Category is required")
    private Integer salaryCategoryId;

    @NotNull(message = "isPermissionAllowed is required")
    private Boolean isPermissionAllowed;

    private Integer totalHours;
    
    private Integer slots;
    
    private Boolean isActive = true;
}
