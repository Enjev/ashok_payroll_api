package com.jeevantech.payroll.dto.request.salary;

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
}
