package com.jeevantech.payroll.dto.response.salary;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
public class PayrollRunEntryResponse {
    private Long id;
    private Long runId;
    private String empNo;
    private String empName;
    private String department;
    
    private Integer workingDays;
    private BigDecimal lopDays;
    private BigDecimal paidDays;
    
    private BigDecimal grossEarnings;
    private BigDecimal totalDeductions;
    private BigDecimal netPay;
    
    private BigDecimal tdsDeducted;
    private BigDecimal pfEmployee;
    private BigDecimal pfEmployer;
    private BigDecimal esiEmployee;
    private BigDecimal esiEmployer;
    
    private String status;
    
    private List<LineItem> lines;
    
    @Data
    @Builder
    public static class LineItem {
        private String variableName;
        private String lineType;
        private BigDecimal amount;
    }
}
