package com.jeevantech.payroll.dto.response.dashboard;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RecruitmentAlertResponse {

    private LocalDate date;
    private String formattedDate;

    // Filter metadata
    @Builder.Default
    private List<FilterOption> branches = new ArrayList<>();
    @Builder.Default
    private List<FilterOption> divisions = new ArrayList<>();

    // Selected identifiers
    private Integer selectedBranchId;
    private String selectedBranchName;
    private Integer selectedDivisionId;
    private String selectedDivisionName;

    // Recruitment alert banner status
    private boolean hasRecruitmentAlert;
    private Double totalShortageCount;

    // Table department rows
    @Builder.Default
    private List<DepartmentRecruitmentItem> departmentRows = new ArrayList<>();

    // Summary footer row
    private DepartmentRecruitmentItem divisionTotal;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class FilterOption {
        private Integer id;
        private String name;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DepartmentRecruitmentItem {
        private Integer departmentId;
        private String departmentName;

        // Attendance-based working manpower (Present, On Duty, Half Day, Holiday Work)
        private Double present;
        private Integer presentCount;
        private Double presentHours;

        // Week Off employees
        private Integer weekOff;

        // Leave & Absent employees
        private Integer leave;

        // Overtime (8 hrs = 1 employee-day)
        private Double ot;
        private Double otHours;
        private Integer otCount;

        // Total actual manpower (present + ot)
        private Double total;

        // Required manpower from master
        private Double required;

        // Difference = total - required
        private Double difference;

        // Status & Alert
        // Boxed on purpose: Lombok turns a primitive `isAlert` into isAlert()/JSON "alert", so the
        // client's `isAlert` was always undefined and shortages showed as "0 (Met)".
        private Boolean isAlert;
        private String status; // "SHORTAGE", "EXCESS", "MET"
        private String statusLabel; // e.g. "-2 Shortage", "+1.5 Excess", "0 Met"
    }
}
