package com.jeevantech.payroll.dto.salary.distribution;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentDistributionSaveRequest {

    @NotNull(message = "Earnings type is required")
    private String earningsType;

    @NotNull(message = "Earning period is required")
    private String earningPeriod;

    private LocalDate paidDate;

    private String targetStatus;

    @NotEmpty(message = "At least one employee payment record must be selected")
    @Valid
    private List<PaymentDistributionItemDTO> items;
}