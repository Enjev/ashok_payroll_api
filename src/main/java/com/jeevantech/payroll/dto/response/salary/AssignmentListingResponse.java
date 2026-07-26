package com.jeevantech.payroll.dto.response.salary;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AssignmentListingResponse {

    private Integer assignmentId;
    private String variableType;      // ALLOWANCE or DEDUCTION
    private String variableName;
    private Integer variableId;
    private Long totalEmployees;      // Count of employees in this assignment
    private BigDecimal amount;
    private LocalDate effectiveFromDate;
    private String status;
}
