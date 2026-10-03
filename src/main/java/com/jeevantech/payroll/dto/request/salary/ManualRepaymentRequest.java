package com.jeevantech.payroll.dto.request.salary;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
public class ManualRepaymentRequest {
    @NotBlank
    private String paymentType;
    
    private BigDecimal amount;
    private String partPaymentStrategy;
    private String remarks;
    private LocalDate paymentDate;
}
