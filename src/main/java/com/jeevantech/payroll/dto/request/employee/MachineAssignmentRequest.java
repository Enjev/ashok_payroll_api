package com.jeevantech.payroll.dto.request.employee;

import lombok.Data;
import java.time.LocalDate;

@Data
public class MachineAssignmentRequest {
    private String empNo;
    private Integer machineId;
    private Integer shiftId;
    private Integer workCapacityId;
    private Integer jobDetailId;
    
    // Performance update fields
    private String efficiencyText;
    private String workHours;
    private String performance;
}
