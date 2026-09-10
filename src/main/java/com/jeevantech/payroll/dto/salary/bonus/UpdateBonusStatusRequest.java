package com.jeevantech.payroll.dto.salary.bonus;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateBonusStatusRequest {

    @NotBlank(message = "Status is required")
    private String status;

    private Boolean isPaid;
}