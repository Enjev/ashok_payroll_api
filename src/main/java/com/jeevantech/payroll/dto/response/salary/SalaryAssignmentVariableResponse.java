package com.jeevantech.payroll.dto.response.salary;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SalaryAssignmentVariableResponse {

    private Long id;
    private Integer variableId;
    private String variableName;
    private String lineType;
    private BigDecimal amount;
}
