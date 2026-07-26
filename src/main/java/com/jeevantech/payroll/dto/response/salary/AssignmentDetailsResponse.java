package com.jeevantech.payroll.dto.response.salary;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AssignmentDetailsResponse {

    private Integer assignmentId;
    private String variableType;       // ALLOWANCE or DEDUCTION
    private String variableName;
    private Integer variableId;
    private BigDecimal amount;
    private LocalDate effectiveFromDate;
    private String status;
    private Long totalEmployees;
    private List<EmployeeDetail> employees;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EmployeeDetail {
        private String empNo;
        private String empName;
        private String department;
        private String designation;
        private String status;
    }
}
