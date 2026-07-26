package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request object for creating overtime request")
public class OvertimeRequest {

    @NotBlank(message = "Employee number is required")
    @Schema(description = "Employee number", example = "EMP001", requiredMode = Schema.RequiredMode.REQUIRED)
    private String empNo;

    @Schema(description = "Branch code", example = "BR001", requiredMode = Schema.RequiredMode.NOT_REQUIRED)
    private String branchCode;

    @NotNull(message = "Overtime date is required")
    @Schema(description = "Overtime date", example = "2024-12-25", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalDate overtimeDate;

    @NotNull(message = "OT start time is required")
    @Schema(description = "OT start time", example = "18:00", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalTime otStartTime;

    @NotNull(message = "OT end time is required")
    @Schema(description = "OT end time", example = "21:00", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalTime otEndTime;

    @DecimalMin(value = "1.0", message = "OT rate multiplier must be at least 1.0")
    @DecimalMax(value = "3.0", message = "OT rate multiplier must not exceed 3.0")
    @Schema(description = "OT rate multiplier", example = "1.5")
    @Builder.Default
    private BigDecimal otRateMultiplier = BigDecimal.ONE;

    @Schema(description = "Approver employee number", example = "EMP002")
    private String approverEmpNo;

    @Size(max = 500, message = "Comments must not exceed 500 characters")
    @Schema(description = "Comments/reason for OT", example = "Project deadline work")
    private String comments;
}
