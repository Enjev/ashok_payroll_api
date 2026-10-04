package com.jeevantech.payroll.dto.response.dashboard;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TurnoverComparisonResponse {

    private String baseMonth;

    @Builder.Default
    private List<MonthMeta> months = new ArrayList<>();

    @Builder.Default
    private List<FilterOption> branches = new ArrayList<>();
    @Builder.Default
    private List<FilterOption> divisions = new ArrayList<>();

    private Integer selectedBranchId;
    private String selectedBranchName;
    private Integer selectedDivisionId;
    private String selectedDivisionName;

    @Builder.Default
    private List<DepartmentTurnoverRow> departmentRows = new ArrayList<>();

    private DepartmentTurnoverRow divisionTotal;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class MonthMeta {
        private String monthKey;     // e.g. "2026-07"
        private String monthLabel;   // e.g. "Jul 2026"
        private String columnHeader; // e.g. "month3"
    }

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
    public static class DepartmentTurnoverRow {
        private Integer departmentId;
        private String departmentName;

        // Month 3 (2 months ago)
        private int month3AddNew;
        private int month3Left;

        // Month 2 (1 month ago)
        private int month2AddNew;
        private int month2Left;

        // Month 1 (Current / Base month)
        private int month1AddNew;
        private int month1Left;
    }
}
