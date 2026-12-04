package com.jeevantech.payroll.dto.request.salary;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.Set;

/**
 * Records the salary on the payroll documents as paid. Amounts and employee accounts are never taken
 * from the request: {@code expectedCount} and {@code expectedTotal} only confirm that the server still
 * works out what the user was looking at.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PayrollPaymentRequest {

    @NotBlank(message = "payMonth is required")
    private String payMonth;
    private Long runId;
    private Integer branchId;

    @NotNull(message = "Choose the company account the salary was paid from")
    private Integer companyBankAccountId;

    @NotNull(message = "Paid date is required")
    private LocalDate paidDate;

    @NotEmpty(message = "Choose at least one of NEFT, Transfer and Cash")
    private Set<@Pattern(regexp = "NEFT|TRANSFER|CASH", message = "Unknown payment type") String> modes;

    private int expectedCount;
    private long expectedTotal;
}
