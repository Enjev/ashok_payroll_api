package com.jeevantech.payroll.dto.master;

import lombok.Data;

@Data
public class RequiredManPowerResponse {
    private Integer id;
    private Integer divisionId;
    private String divisionName;
    private Integer departmentId;
    private String departmentName;
    private Integer shiftId;
    private String shiftName;
    private Integer manPowerNeeded;
    private Integer weekoffManPower;
    private Integer absentees;
    private Boolean isActive;
}
