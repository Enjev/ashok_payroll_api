package com.jeevantech.payroll.dto.request.salary;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class LoanCreateRequest {
    @NotBlank
    private String empNo;
    @NotNull
    private Integer loanTypeLookupId;
    
    private Integer branchId;
    
    @NotNull
    @Positive
    private BigDecimal principal;
    
    @NotNull
    private LocalDate sanctionedDate;
    
    @NotNull
    @Positive
    private Integer totalInstallments;
    
    @NotNull
    @Positive
    private BigDecimal emiAmount;
    
    private BigDecimal interestRate;
    private String remarks;
    private String firstPayMonth;

    /** A single instalment can never be more than the principal plus its interest. */
    @JsonIgnore
    @AssertTrue(message = "Instalment amount cannot exceed the loan amount")
    public boolean isEmiWithinPrincipal() {
        if (principal == null || emiAmount == null) {
            return true; // reported by @NotNull
        }
        BigDecimal rate = interestRate == null || interestRate.signum() < 0 ? BigDecimal.ZERO : interestRate;
        BigDecimal ceiling = principal.add(principal.multiply(rate).divide(BigDecimal.valueOf(100)));
        return emiAmount.compareTo(ceiling) <= 0;
    }
}
