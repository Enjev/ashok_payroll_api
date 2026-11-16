package com.jeevantech.payroll.dto.response.employee;

import lombok.Data;
import lombok.Builder;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MachineAssignmentResponse {
    private String id;
    private String empNo;
    private String empName;
    private String division;
    private String department;
    private String skill;
    private String grade;
    private String displayWorkCapacity;
    private String displayJobDesc;
    private String displayEfficiency;
    private String categoryName;
    private Integer categoryId;
    private Integer workGradeId;
    private String workGradeName;
    
    @Data
    @AllArgsConstructor
    @NoArgsConstructor
    public static class GradeOption {
        private Integer id;
        private String grade;
    }
    private List<GradeOption> availableGrades;
    
    // Assigned values
    private String shiftName;
    private Integer shiftId;
    private String attendDate;
    private String punchInTime;
    private Integer expectedMachineCount;
    private Integer actualMachineCount;
    private String assignedDepartment;
    private List<Integer> machineIds;
    private String machineNo;
    private String machineDivision;
    private String machineDepartment;
    private String machineCompareStatus;
    
    // Performance values
    private String efficiencyText;
    private String workHours;
    private String performance;
    private String remarks;

    // Filter fields
    private Integer branchId;
    private String branchName;
    private Integer designationId;
    private String designationName;
    private Integer departmentId;
    private List<Integer> workCapacityIds;
    private List<Integer> jobDetailIds;
}
