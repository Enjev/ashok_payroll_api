package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TravelDeductionAssignmentResponse {
    private Long id;
    private Integer travelDeductionId;
    private String empNo;
    private String empName;
    private String department;
    private Integer departmentId;
    private String designation;
    private String branchName;
    private Integer branchId;
    private String accommodation;
    private LocalDate effectiveFrom;
    private LocalDate effectiveTo;
    private String status;
    private String ruleName;
    private java.math.BigDecimal amountPerDay;
}
