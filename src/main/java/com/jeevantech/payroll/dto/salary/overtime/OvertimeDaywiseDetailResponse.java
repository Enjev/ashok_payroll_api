package com.jeevantech.payroll.dto.salary.overtime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OvertimeDaywiseDetailResponse {
    private String empNo;
    private String empName;
    private String department;
    private String designation;
    private String branchName;
    private String salaryCategoryName;
    private String salaryType;
    private Integer year;
    private Integer month;
    private BigDecimal baseSalary;
    private BigDecimal dailySalary;
    private BigDecimal workingHoursPerDay;
    private BigDecimal hourlySalary;
    private BigDecimal totalOvertimeHours;
    private String rateMultiplier;
    private BigDecimal multiplierValue;
    private BigDecimal totalOvertimeAmount;
    private List<DayRecord> dayRecords;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DayRecord {
        private LocalDate date;
        private String dayOfWeek;
        private String shiftCode;
        private String shiftName;
        private LocalTime inTime;
        private LocalTime outTime;
        private BigDecimal totalWorkHours;
        private Integer overtimeMinutes;
        private BigDecimal overtimeHours;
        private String rateMultiplier;
        private BigDecimal dailyOvertimeAmount;
        private String attendanceStatus;
    }
}