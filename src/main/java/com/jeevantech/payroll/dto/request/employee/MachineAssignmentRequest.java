package com.jeevantech.payroll.dto.request.employee;

import lombok.Data;
import java.time.LocalDate;
import java.util.List;

@Data
public class MachineAssignmentRequest {
    private String empNo;
    private Integer machineId;
    private Integer shiftId;
    private List<Integer> workCapacityIds;
    private List<Integer> jobDetailIds;
    
    // Performance update fields
    private String efficiencyText;
    private String workHours;
    private String performance;
}
