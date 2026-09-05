package com.jeevantech.payroll.dto.request.leave;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateEarnedLeaveRequest {
    private BigDecimal totalWorkingDays;
    private BigDecimal remainingDays;
    private BigDecimal openingRemainingDays;
    private BigDecimal calendarYearWorkingDays;
    private BigDecimal elDays;
    private BigDecimal elPaidDays;
    private BigDecimal salaryRate;
    private BigDecimal elPaidAmount;
    private String remarks;
}
