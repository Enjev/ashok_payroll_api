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
    
    /**
     * A work grade the employee may work under, with the division, department, work capacities and
     * job descriptions that go with it. The assign-machine dialog shows these as read-only text and
     * offers only the machines of the grade's department.
     */
    @Data
    @Builder
    @AllArgsConstructor
    @NoArgsConstructor
    public static class GradeOption {
        private Integer id;
        private String grade;
        private Long divisionId;
        private String divisionName;
        private Long departmentId;
        private String departmentName;
        private List<Integer> workCapacityIds;
        private List<String> workCapacityNames;
        private List<Integer> jobDetailIds;
        private List<String> jobDetailNames;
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
