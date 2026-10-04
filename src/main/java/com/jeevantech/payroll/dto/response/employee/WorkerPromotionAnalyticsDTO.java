package com.jeevantech.payroll.dto.response.employee;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Data
@Builder
public class WorkerPromotionAnalyticsDTO {
    private String empNo;
    private String empName;
    private LocalDate dateOfJoining;
    private String tenureText;
    private String departmentName;
    private String divisionName;
    private String branchName;

    // Current Grade & Compensation
    private Integer currentGradeId;
    private String currentGradeName;
    private String currentSkill;
    private BigDecimal currentBaseSalary;
    private BigDecimal currentIncrement;
    private BigDecimal currentTotalSalary;
    private List<String> currentAdditionalGradeNames;

    // Attendance Metrics (Past 90 Days)
    private Integer totalCalendarDays;
    private Integer expectedShifts;
    private Integer totalLoggedShifts;
    private Integer presentDays;
    private Integer halfDays;
    private Integer workedHolidays;
    private Integer absentDays;
    private BigDecimal attendancePercentage;

    // Performance & Capacity Metrics
    private BigDecimal avgEfficiencyPercentage;
    private BigDecimal targetEfficiencyPercentage;
    private Integer expectedMachineCount;
    private Double avgActualMachineCount;

    // Intelligent Fit Evaluation
    private BigDecimal worthinessPercentage;
    private BigDecimal notRecommendedPercentage;
    private String recommendationStatus; // "HIGH_FIT", "MODERATE_FIT", "NOT_RECOMMENDED"
    private String recommendationReason;

    // Historical Details
    private List<DailyMachineWorkDTO> machineWorkHistory;
    /** Completed task-team days in the same window, with the person's own rating. */
    private List<DailyTaskWorkDTO> taskWorkHistory;
    /** Average of the person's task efficiency (rating x 10) over those days; null when none. */
    private BigDecimal avgTaskEfficiencyPercentage;
    private Integer taskDays;
    private List<PerformanceLogDTO> merits;
    private List<PerformanceLogDTO> demerits;

    // Hierarchy
    private String supervisorEmpNo;
    private String supervisorName;
    private String managerEmpNo;
    private String managerName;

    @Data
    @Builder
    public static class DailyMachineWorkDTO {
        private String date;
        private String shiftName;
        private String assignedGrade;
        private String machineNames;
        private Integer expectedMachineCount;
        private Integer actualMachineCount;
        private String machineCompareStatus;
        private String workHours;
        private String efficiencyText;
        private String performance;
        private String attendanceStatus;
    }

    @Data
    @Builder
    public static class DailyTaskWorkDTO {
        private String date;
        private String taskNames;
        private BigDecimal estimatedHours;
        private BigDecimal workedHours;
        private BigDecimal overrunHours;
        private BigDecimal teamRating;
        private BigDecimal rating;
        private BigDecimal efficiencyPercent;
        /** Bad, Good or Better. */
        private String performance;
        private Integer teamSize;
        /** Low, Equal or High: team size against the persons the tasks need. */
        private String headcountStatus;
    }

    @Data
    @Builder
    public static class PerformanceLogDTO {
        private Long id;
        private String logType; // MERIT or DEMERIT
        private String title;
        private String description;
        private LocalDate logDate;
        private String managerEmpNo;
        /** Name of whoever logged it. The dossier's "Logged By" column showed a bare number. */
        private String managerName;
    }
}
