package com.jeevantech.payroll.dto.response.dashboard;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DivisionWorkAnalyticsResponse {

    private long totalDivisions;
    private List<DivisionInfo> divisions;

    private String period;
    private LocalDate startDate;
    private LocalDate endDate;
    private Integer selectedDivisionId;
    private String selectedDivisionName;
    private String salaryCategory;

    private List<DivisionSummaryItem> divisionSummaries;
    private List<DepartmentAnalyticsItem> departmentAnalytics;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DivisionInfo {
        private Integer id;
        private String name;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DivisionSummaryItem {
        private Integer divisionId;
        private String divisionName;
        private long totalAssigned;
        private long badCount;
        private long goodCount;
        private long betterCount;
        private long lowCount;
        private long equalCount;
        private long highCount;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DepartmentAnalyticsItem {
        private Integer departmentId;
        private String departmentName;
        private Integer divisionId;
        private String divisionName;

        // Requirement 3: Bad, Good, Better
        private long badCount;
        private long goodCount;
        private long betterCount;
        private long totalPerformanceLogged;

        // Requirement 4: Low, Equal, High
        private long lowCount;
        private long equalCount;
        private long highCount;
        private long totalGradeAnalyzed;
    }
}
