package com.jeevantech.payroll.dto.response.employee;

import lombok.Builder;
import lombok.Data;

/**
 * One employee's machine-work result as the Performance Reports list it under a shift. Only what the
 * report shows: no punch-in time and no logged work hours, which Work Management keeps for itself.
 */
@Data
@Builder
public class PerformanceEmployeeRow {
    private String id;
    private String empNo;
    private String empName;
    private String attendDate;
    private String machineDivision;
    private String machineDepartment;
    private String categoryName;
    private String shiftName;
    private String grade;
    private Integer expectedMachineCount;
    private Integer actualMachineCount;
    /** High, Equal or Low. */
    private String machineCompareStatus;
    private String machineNo;
    private String efficiencyText;
    /** Bad, Good or Better. */
    private String performance;
    private String remarks;

    public static PerformanceEmployeeRow from(MachineAssignmentResponse r) {
        return PerformanceEmployeeRow.builder()
                .id(r.getId())
                .empNo(r.getEmpNo())
                .empName(r.getEmpName())
                .attendDate(r.getAttendDate())
                .machineDivision(r.getMachineDivision())
                .machineDepartment(r.getMachineDepartment())
                .categoryName(r.getCategoryName())
                .shiftName(r.getShiftName())
                .grade(r.getGrade())
                .expectedMachineCount(r.getExpectedMachineCount())
                .actualMachineCount(r.getActualMachineCount())
                .machineCompareStatus(r.getMachineCompareStatus())
                .machineNo(r.getMachineNo())
                .efficiencyText(r.getEfficiencyText())
                .performance(r.getPerformance())
                .remarks(r.getRemarks())
                .build();
    }
}
