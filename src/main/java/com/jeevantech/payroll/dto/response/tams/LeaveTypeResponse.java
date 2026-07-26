package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Response object for leave type details")
public class LeaveTypeResponse {

    @Schema(description = "Leave type ID", example = "1")
    private Integer leaveTypeId;

    @Schema(description = "Unique leave code", example = "CL")
    private String leaveCode;

    @Schema(description = "Leave type name", example = "Casual Leave")
    private String leaveName;

    @Schema(description = "Is this a paid leave?", example = "true")
    private Boolean isPaid;

    @Schema(description = "Annual leave quota", example = "12")
    private Integer yearlyQuota;

    @Schema(description = "Allow carry forward to next year?", example = "false")
    private Boolean isCarryForward;

    @Schema(description = "Maximum days that can be carried forward", example = "5")
    private Integer maxCarryForwardDays;

    @Schema(description = "Allow encashment?", example = "false")
    private Boolean isEncashable;

    @Schema(description = "Maximum days that can be encashed", example = "10")
    private Integer maxEncashDays;

    @Schema(description = "Maximum consecutive days allowed", example = "3")
    private Integer maxConsecutiveDays;

    @Schema(description = "Minimum days notice required", example = "1")
    private Integer minDaysNotice;

    @Schema(description = "Is document attachment required?", example = "false")
    private Boolean requiresAttachment;

    @Schema(description = "Active status", example = "true")
    private Boolean isActive;

    @Schema(description = "Created by user")
    private String createdBy;

    @Schema(description = "Creation timestamp")
    private LocalDateTime createdDateTime;

    @Schema(description = "Updated by user")
    private String updatedBy;

    @Schema(description = "Update timestamp")
    private LocalDateTime updatedDateTime;
}

