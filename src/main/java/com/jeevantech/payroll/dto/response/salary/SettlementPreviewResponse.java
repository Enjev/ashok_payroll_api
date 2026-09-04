package com.jeevantech.payroll.dto.response.salary;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SettlementPreviewResponse {
    private String empNo;
    private String employeeName;
    private LocalDate lastWorkingDay;
    private LocalDate dateOfJoining;
    private Integer tenureYears;
    private Integer tenureMonths;
    
    // Earning Components
    private BigDecimal finalMonthSalary; // Computed via engine
    private BigDecimal leaveEncashmentAmount;
    private BigDecimal leaveBalance;
    private BigDecimal gratuityAmount;
    private BigDecimal noticePeriodPayout;
    private BigDecimal otherEarnings;
    
    // Deduction Components
    private BigDecimal noticePeriodRecovery;
    private BigDecimal assetRecovery;
    private BigDecimal otherDeductions;
    
    // Total
    private BigDecimal netSettlementAmount;
    
    // Breakdown Notes
    private String calculationNotes;

    // Existing Settlement Status & Metadata (if already saved)
    private Long settlementId;
    private String status;
    private Integer noticePeriodRequiredDays;
    private Integer noticePeriodServedDays;
    private String remarks;
}
