package com.jeevantech.payroll.dto.response.salary;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SalaryAssignmentResponse {

    private Long id;
    private String empNo;
    private String empName;
    private String departmentName;
    private Integer departmentId;
    private String designationName;
    private Integer designationId;
    private Integer salaryCategoryId;
    private String salaryCategoryName;
    private BigDecimal totalSalary;
    private BigDecimal incrementAmount;
    private LocalDate effectiveDate;
    private LocalDate effectiveTo;
    private String status;
    private String approvedByEmpNo;
    private String approvedByName;
    private LocalDateTime approvedAt;
    private String rejectionReason;
    private Boolean isPercentageMode;
    private List<SalaryAssignmentVariableResponse> variables;
}
