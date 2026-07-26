package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class JobResponse {
    private LocalDate dateOfJoining;
    private String category;
    private String division;
    private String department;
    private String designation;
    private String reportsTo;
    private String reportsToEmpNo;
    private String reportsTo2;
    private String reportsToEmpNo2;
    private String reportsTo3;
    private String reportsToEmpNo3;
    private String reportsTo4;
    private String reportsToEmpNo4;
    private String reportsTo5;
    private String reportsToEmpNo5;

    private String branchName;
    private String branchCode;
    
    // ID fields for prefilling dropdowns
    private Integer categoryId;
    private Integer divisionId;
    private Integer departmentId;
    private Integer designationId;
    private Integer branchId;
    private Integer salaryCategoryId;
    private String salaryCategoryName;
    private Integer accommodationId;
    private String accommodationName;

    // A structured list for easier frontend consumption
    private List<ManagerInfo> reportingManagers;
    /** Split list of day names derived from the WEEK_OFF lookup value, e.g. ["SATURDAY","SUNDAY"]. Used for display. */
    private List<String> weekOffDays;
    /** ID of the WEEK_OFF lookup entry — used to pre-fill the week-off dropdown on edit. */
    private Integer weekOffDayId;
    /** Display label of the WEEK_OFF lookup entry, e.g. "Saturday & Sunday". */
    private String weekOffDayLabel;
    private BigDecimal ctc;
    private BigDecimal basicSalary;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ManagerInfo {
        private String empNo;
        private String empName;
        private Integer priority;
    }
}
