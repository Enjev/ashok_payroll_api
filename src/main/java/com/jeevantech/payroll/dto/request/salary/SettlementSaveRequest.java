package com.jeevantech.payroll.dto.request.salary;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class SettlementSaveRequest {
    
    @NotNull(message = "Notice period required days must be provided")
    private Integer noticePeriodRequiredDays;
    
    @NotNull(message = "Notice period served days must be provided")
    private Integer noticePeriodServedDays;
    
    private BigDecimal noticePeriodPayout = BigDecimal.ZERO;
    private BigDecimal noticePeriodRecovery = BigDecimal.ZERO;
    
    private BigDecimal assetRecovery = BigDecimal.ZERO;
    private BigDecimal otherEarnings = BigDecimal.ZERO;
    private BigDecimal otherDeductions = BigDecimal.ZERO;
    
    private String remarks;
}
