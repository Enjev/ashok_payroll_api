package com.jeevantech.payroll.dto.request.salary;

import jakarta.validation.constraints.*;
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
public class AssignEmployeesRequest {

    @NotBlank(message = "Variable type is required")
    @Pattern(regexp = "ALLOWANCE|INCENTIVE|DEDUCTION", message = "Variable type must be ALLOWANCE, INCENTIVE, or DEDUCTION")
    private String variableType;

    @NotBlank(message = "Variable name is required")
    @Size(min = 3, max = 100, message = "Variable name must be between 3 and 100 characters")
    private String variableName;

    @NotNull(message = "Variable ID is required")
    private Integer variableId;

    @DecimalMin(value = "0.01", message = "Amount must be greater than 0")
    @Digits(integer = 10, fraction = 2, message = "Amount must have at most 10 digits before decimal and 2 after")
    private BigDecimal amount;

    @NotNull(message = "Effective from date is required")
    // Allow any effective date: past, present, or future
    private LocalDate effectiveFromDate;

    @NotBlank(message = "Pay month is required")
    @Pattern(regexp = "^\\d{4}-\\d{2}$", message = "Pay month must be in YYYY-MM format")
    private String payMonth;

    @NotNull(message = "Employees list is required")
    @NotEmpty(message = "At least one employee must be selected")
    private List<EmployeeAssignmentRequest> employees;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EmployeeAssignmentRequest {

        @NotBlank(message = "Employee number is required")
        private String empNo;

        @DecimalMin(value = "0.00", message = "Amount cannot be negative")
        @Digits(integer = 10, fraction = 2, message = "Amount must have at most 10 digits before decimal and 2 after")
        private BigDecimal amount;
    }
}

