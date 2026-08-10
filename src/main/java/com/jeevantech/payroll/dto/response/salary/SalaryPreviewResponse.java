package com.jeevantech.payroll.dto.response.salary;


import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
public class SalaryPreviewResponse {
    private String key;
    private String empNo;
    private String empName;
    private String department;
    
    private Integer totalDays;
    private BigDecimal paidDays;
    private BigDecimal lopDays;
    private BigDecimal overtimeHours;
    private List<LopDetail> lopDetails;
    
    private BigDecimal grossSalary;
    private BigDecimal deductions;
    private BigDecimal netSalary;
    
    private Breakdown breakdown;
    
    @Data
    @Builder
    public static class LopDetail {
        private String date;
        private String reason;
    }
    
    @Data
    @Builder
    public static class Breakdown {
        private BigDecimal basic;
        private BigDecimal hra;
        private BigDecimal specialAllowance;
        private BigDecimal pfEmployee;
        private BigDecimal esiEmployee;
        private BigDecimal pfEmployer;
        private BigDecimal esiEmployer;
        private BigDecimal overtimePay;
        private BigDecimal lopDeduction;
        private BigDecimal customAllowances;
        private BigDecimal customDeductions;
        private java.util.Map<String, BigDecimal> dynamicEarnings;
    }
}
