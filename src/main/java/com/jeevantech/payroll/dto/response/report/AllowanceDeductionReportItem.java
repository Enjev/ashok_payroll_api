package com.jeevantech.payroll.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AllowanceDeductionReportItem {
    private Integer sno;
    private String empNo;
    private String empName;
    private String category;
    private String department;
    private String division;
    private String designation;
    private String branchName;
    private Integer branchId;
    private String gender;
    private String accommodation;
    private Integer variableId;
    private String variableName;
    private BigDecimal amount;
    private String variableType; // "Incentive" or "Deduction"
    private String payMonth;
    private String calculationDetail;
    private String source; // "MASTER_RULE" or "ASSIGNED"
}
