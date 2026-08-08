package com.jeevantech.payroll.dto.master;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttendanceRewardDTO {
    private Integer id;

    @NotBlank(message = "Description is required")
    private String description;

    @NotNull(message = "Minimum leaves is required")
    @DecimalMin(value = "0", message = "Minimum leaves cannot be negative")
    private BigDecimal minLeaves;

    @NotNull(message = "Maximum leaves is required")
    @DecimalMin(value = "0", message = "Maximum leaves cannot be negative")
    private BigDecimal maxLeaves;

    @NotNull(message = "Reward amount is required")
    @DecimalMin(value = "0", message = "Reward amount cannot be negative")
    private BigDecimal rewardAmount;

    private Integer status;
}
