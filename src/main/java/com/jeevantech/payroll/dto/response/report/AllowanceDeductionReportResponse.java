package com.jeevantech.payroll.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AllowanceDeductionReportResponse {
    private String payMonth;
    private int totalRecords;
    private int totalEmployees;
    private BigDecimal totalIncentives;
    private BigDecimal totalDeductions;
    private BigDecimal netAmount;
    private List<AllowanceDeductionReportItem> records;
    /** True when rule-calculated rows were cut short; totals under-count and the UI must warn. */
    private boolean truncated;
    private String warning;
}
