package com.jeevantech.payroll.dto.request.employee;

import lombok.Data;
import java.time.LocalDate;
import java.util.List;

@Data
public class MachineAssignmentRequest {
    private String empNo;
    private List<Integer> machineIds;
    private Integer shiftId;
    private List<Integer> workCapacityIds;
    private List<Integer> jobDetailIds;
    private Integer workGradeId;
    private LocalDate date;
    
    // Performance update fields
    private String efficiencyText;
    private String workHours;
    private String performance;

    @jakarta.validation.constraints.Size(max = 500, message = "Remarks must be at most 500 characters")
    private String remarks;
}
