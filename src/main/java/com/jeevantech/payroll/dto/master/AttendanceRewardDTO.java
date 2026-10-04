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

    @NotNull(message = "Salary Category is required")
    private Integer salaryCategoryId;

    private String salaryCategoryName;

    @NotNull(message = "Variable Type is required")
    private Integer variableType;

    @NotNull(message = "Variable is required")
    private Integer variableId;

    private String variableName;

    @NotNull(message = "Minimum leaves is required")
    @DecimalMin(value = "0", message = "Minimum leaves cannot be negative")
    @jakarta.validation.constraints.DecimalMax(value = "365", message = "Leaves cannot exceed 365")
    private BigDecimal minLeaves;

    @NotNull(message = "Maximum leaves is required")
    @DecimalMin(value = "0", message = "Maximum leaves cannot be negative")
    @jakarta.validation.constraints.DecimalMax(value = "365", message = "Leaves cannot exceed 365")
    private BigDecimal maxLeaves;

    @NotNull(message = "Reward amount is required")
    @DecimalMin(value = "0", message = "Reward amount cannot be negative")
    @jakarta.validation.constraints.DecimalMax(value = "99999999.99", message = "Reward amount too large")
    private BigDecimal rewardAmount;

    private Integer status;
}
