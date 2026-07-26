package com.jeevantech.payroll.dto.response.master;

import lombok.Data;

@Data
public class MachineResponse {
    private Integer machineId;
    private String machineName;
    private Long divisionId;
    private Long departmentId;
    private Integer isActive;
    
    private String divisionName;
    private String departmentName;
}
