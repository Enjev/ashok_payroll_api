package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request object for creating/updating a leave type")
public class LeaveTypeRequest {

    @Schema(description = "Leave type ID (for updates)", example = "1")
    private Integer leaveTypeId;

    @NotBlank(message = "Leave code is required")
    @Size(max = 20, message = "Leave code must not exceed 20 characters")
    @Schema(description = "Unique leave code", example = "CL", requiredMode = Schema.RequiredMode.REQUIRED)
    private String leaveCode;

    @NotBlank(message = "Leave name is required")
    @Size(max = 100, message = "Leave name must not exceed 100 characters")
    @Schema(description = "Leave type name", example = "Casual Leave", requiredMode = Schema.RequiredMode.REQUIRED)
    private String leaveName;

    @Schema(description = "Is this a paid leave?", example = "true")
    @Builder.Default
    private Boolean isPaid = true;

    @NotNull(message = "Yearly quota is required")
    @Min(value = 0, message = "Yearly quota cannot be negative")
    @Schema(description = "Annual leave quota", example = "12", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer yearlyQuota;

    @Schema(description = "Allow carry forward to next year?", example = "false")
    @Builder.Default
    private Boolean isCarryForward = false;

    @Min(value = 0, message = "Max carry forward days cannot be negative")
    @Schema(description = "Maximum days that can be carried forward", example = "5")
    @Builder.Default
    private Integer maxCarryForwardDays = 0;

    @Schema(description = "Allow encashment?", example = "false")
    @Builder.Default
    private Boolean isEncashable = false;

    @Min(value = 0, message = "Max encash days cannot be negative")
    @Schema(description = "Maximum days that can be encashed", example = "10")
    @Builder.Default
    private Integer maxEncashDays = 0;

    @Min(value = 0, message = "Max consecutive days cannot be negative")
    @Schema(description = "Maximum consecutive days allowed", example = "3")
    private Integer maxConsecutiveDays;

    @Min(value = 0, message = "Min days notice cannot be negative")
    @Schema(description = "Minimum days notice required", example = "1")
    @Builder.Default
    private Integer minDaysNotice = 0;

    @Schema(description = "Is document attachment required?", example = "false")
    @Builder.Default
    private Boolean requiresAttachment = false;

    @Schema(description = "Active status", example = "true")
    @Builder.Default
    private Boolean isActive = true;
}

