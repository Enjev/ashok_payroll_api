package com.jeevantech.payroll.dto.response.leave;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EarnedLeaveMonthDetailDTO {
    private Integer monthNumber;
    private String monthName;
    private BigDecimal presentDays;
    private Integer totalWorkingDays;
    private BigDecimal absentDays;
    private BigDecimal elDays;
    private Boolean isEligible;

    // Breakdown fields for Present, On Duty, Holiday, Working, and Half Day
    private BigDecimal onDutyDays;
    private Integer holidayDays;
    private Integer holidayWorkedDays;
    private BigDecimal halfDays;
    private BigDecimal eligibleWorkingDays;
}
