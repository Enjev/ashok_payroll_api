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
public class ShiftManpowerAnalyticsResponse {

    private LocalDate date;
    private String formattedDate;

    // Filter options
    @Builder.Default
    private List<FilterOption> branches = new ArrayList<>();
    @Builder.Default
    private List<FilterOption> divisions = new ArrayList<>();
    @Builder.Default
    private List<DepartmentFilterOption> departments = new ArrayList<>();

    // Current selection
    private Integer selectedBranchId;
    private String selectedBranchName;
    private Integer selectedDivisionId;
    private String selectedDivisionName;
    private Integer selectedDepartmentId;
    private String selectedDepartmentName;

    // Shift rows for selected department
    @Builder.Default
    private List<ShiftManpowerItem> shifts = new ArrayList<>();

    // Summary footer row
    private ShiftManpowerItem total;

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
    public static class DepartmentFilterOption {
        private Integer id;
        private String name;
        private Integer divisionId;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ShiftManpowerItem {
        private Integer shiftId;
        private String shiftCode;
        private String shiftName;
        private String timing;

        // Required manpower from master
        private Double required;

        // Present manpower (8 hrs = 1 emp-day)
        private Double present;
        private Integer presentCount;
        private Double presentHours;

        // Overtime (8 hrs = 1 emp-day)
        private Double ot;
        private Integer otCount;
        private Double otHours;

        // Total actual manpower (present + ot)
        private Double total;

        // Difference = total - required
        private Double difference;

        // Status: "SHORTAGE", "EXCESS", "BALANCED"
        private String status;
        private String statusLabel;
    }
}
