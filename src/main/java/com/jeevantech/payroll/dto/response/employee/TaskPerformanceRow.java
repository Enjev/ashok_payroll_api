package com.jeevantech.payroll.dto.response.employee;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/** One person's result on one completed task team, as the Work Performance dashboard lists it. */
@Data
@Builder
public class TaskPerformanceRow {
    private LocalDate date;
    private String empNo;
    private String empName;
    private String divisionName;
    private String departmentName;
    private String categoryName;
    private Integer categoryId;
    private Integer branchId;
    private String designationName;
    private Integer shiftId;
    private String shiftName;
    /** What the supervisor wrote when completing the task team in Work Management. */
    private String remarks;
    private String taskNames;
    private BigDecimal estimatedHours;
    private BigDecimal workedHours;
    /** Hours past the estimate; they scale the efficiency down. */
    private BigDecimal overrunHours;
    private BigDecimal teamRating;
    /** The person's own rating (the team rating unless the supervisor changed it). */
    private BigDecimal rating;
    private BigDecimal efficiencyPercent;
    /** Bad, Good or Better. */
    private String performance;
    private Integer teamSize;
    private Integer expectedMin;
    private Integer expectedMax;
    /** Low, Equal or High. */
    private String headcountStatus;
}
