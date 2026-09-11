package com.jeevantech.payroll.dto.salary.distribution;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentDistributionStatusUpdateRequest {

    @NotEmpty(message = "At least one payment distribution ID is required")
    private List<Long> ids;

    @NotBlank(message = "Target status is required")
    private String targetStatus;

    private String remarks;
}
