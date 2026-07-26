package com.jeevantech.payroll.dto.response.master;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.time.LocalTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Response object for shift details")
public class ShiftMasterResponse {

    @Schema(description = "Shift ID", example = "1")
    private Integer shiftId;

    @Schema(description = "Unique shift code", example = "SHIFT-GEN")
    private String shiftCode;

    @Schema(description = "Shift name", example = "General Shift")
    private String shiftName;

    @JsonFormat(pattern = "HH:mm", shape = JsonFormat.Shape.STRING)
    @Schema(type = "string", pattern = "HH:mm", example = "09:00")
    private LocalTime startTime;

    @JsonFormat(pattern = "HH:mm", shape = JsonFormat.Shape.STRING)
    @Schema(type = "string", pattern = "HH:mm", example = "18:00")
    private LocalTime endTime;

    @JsonFormat(pattern = "HH:mm", shape = JsonFormat.Shape.STRING)
    @Schema(type = "string", pattern = "HH:mm", example = "09:15",
            description = "Grace time for late entry - employee marked late only after this time")
    private LocalTime graceInTime;

    @JsonFormat(pattern = "HH:mm", shape = JsonFormat.Shape.STRING)
    @Schema(type = "string", pattern = "HH:mm", example = "17:45",
            description = "Grace time for early exit - employee marked early exit only before this time")
    private LocalTime graceOutTime;

    @Schema(description = "Expected work duration in minutes", example = "480")
    private Integer workDurationMins;

    @Schema(description = "Break duration in minutes", example = "60")
    private Integer breakDurationMins;

    @Schema(description = "Minutes before shift start time that punch-in is allowed. Null = no restriction.", example = "30")
    private Integer earlyInMins;

    @Schema(description = "Minutes before shift end time that punch-out is allowed. Null = no restriction.", example = "15")
    private Integer earlyOutMins;

    // Legacy fields
    @JsonFormat(pattern = "HH:mm", shape = JsonFormat.Shape.STRING)
    @Schema(type = "string", pattern = "HH:mm", example = "09:30")
    private LocalTime inPunchTime;

    @JsonFormat(pattern = "HH:mm", shape = JsonFormat.Shape.STRING)
    @Schema(type = "string", pattern = "HH:mm", example = "18:30")
    private LocalTime outPunchTime;

    @Schema(description = "Shift duration in minutes (legacy)", example = "540")
    private Integer shiftInMinutes;

    @Schema(description = "Legacy status field", example = "1")
    private Integer status;

    @Schema(description = "Active status", example = "true")
    private Boolean isActive;

    private String createdBy;
    private LocalDateTime createdDateTime;
    private String updatedBy;
    private LocalDateTime updatedDateTime;
}
