package com.jeevantech.payroll.dto.response.salary;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmpAllowanceDeductionResponse {

    private Long id;
    private Integer assignmentId;
    private String empNo;
    private String empName;
    private String department;
    private String designation;
    private String variableType; // ALLOWANCE, DEDUCTION
    private Integer variableId;
    private String variableName;
    private BigDecimal amount;
    private LocalDate effectiveFromDate;
    private String payMonth;
    private String status;
    /** True when the line's month is already in a payroll run for this employee, so it cannot change. */
    private boolean locked;
    private String createdBy;
    private LocalDateTime createdDateTime;
    private String updatedBy;
    private LocalDateTime updatedDateTime;
}
