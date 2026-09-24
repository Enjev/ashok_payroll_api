package com.jeevantech.payroll.dto.response.report;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CurrentSalaryDetailItem {

    private String empNo;
    private String empName;
    private String department;
    private String division;
    private String designation;
    private String salaryCategory;
    private Integer branchId;
    private String branchName;
    private String grade;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dos; // Last Date of Increment

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate doj; // Date of Joining

    private BigDecimal basic;
    private BigDecimal da;
    private BigDecimal hra;
    private BigDecimal waAndOther;
    private BigDecimal total;

    private Map<String, BigDecimal> variables;
}
