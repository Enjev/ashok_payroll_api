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
public class AllowanceDeductionResponse {

    private Long id;
    private String name;
    private String type; // ALLOWANCE, DEDUCTION
    private String amountType; // FIXED, PERCENTAGE
    private BigDecimal amount;
    private LocalDate effectiveFromDate;
    private String status; // ACTIVE, INACTIVE
    private String description;
    private String createdBy;
    private LocalDateTime createdDateTime;
    private String updatedBy;
    private LocalDateTime updatedDateTime;
    private List<EmpAllowanceDeductionResponse> assignments;
}
