package com.jeevantech.payroll.dto.master;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class RequiredManPowerRequest {

    @NotNull(message = "Division is required")
    private Integer divisionId;

    @NotNull(message = "Department is required")
    private Integer departmentId;

    @NotNull(message = "Shift is required")
    private Integer shiftId;

    private Integer manPowerNeeded;
    private Integer weekoffManPower;
    private Integer absentees;
    
    private Boolean isActive = true;
}
