package com.jeevantech.payroll.dto.salary.overtime;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OvertimeCalculationResponse {
    private Long id;
    private String empNo;
    private String empName;
    private String division;
    private String department;
    private String designation;
    private String branchName;
    private String companyName;
    private Integer companyId;
    private Integer salaryCategoryId;
    private String salaryCategoryName;
    private String salaryType;
    private Integer calculationYear;
    private Integer calculationMonth;
    private BigDecimal baseSalary;
    private BigDecimal dailySalary;
    private BigDecimal workingHoursPerDay;
    private BigDecimal hourlySalary;
    private Integer overtimeMinutes;
    private BigDecimal overtimeHours;
    private String rateMultiplier;
    private BigDecimal multiplierValue;
    private BigDecimal overtimeAmount;
    private BigDecimal paidAmount;
    private String status;
    private Boolean isSaved;
    private LocalDateTime calculationDate;
    private String remarks;
}