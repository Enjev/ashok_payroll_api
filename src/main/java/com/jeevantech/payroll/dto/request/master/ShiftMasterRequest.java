package com.jeevantech.payroll.dto.request.master;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request object for creating/updating a shift")
public class ShiftMasterRequest {

    @Schema(description = "Shift ID (for updates)", example = "1")
    private Integer shiftId;

    @NotBlank(message = "Shift code is required")
    @Size(max = 20, message = "Shift code must not exceed 20 characters")
    @Schema(description = "Unique shift code", example = "SHIFT-GEN", requiredMode = Schema.RequiredMode.REQUIRED)
    private String shiftCode;

    @NotBlank(message = "Shift name is required")
    @Size(max = 100, message = "Shift name must not exceed 100 characters")
    @Schema(description = "Shift name", example = "General Shift", requiredMode = Schema.RequiredMode.REQUIRED)
    private String shiftName;

    @NotNull(message = "Start time is required")
    @JsonFormat(pattern = "HH:mm", shape = JsonFormat.Shape.STRING)
    @Schema(type = "string", pattern = "HH:mm", example = "09:00", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalTime startTime;

    @NotNull(message = "End time is required")
    @JsonFormat(pattern = "HH:mm", shape = JsonFormat.Shape.STRING)
    @Schema(type = "string", pattern = "HH:mm", example = "18:00", requiredMode = Schema.RequiredMode.REQUIRED)
    private LocalTime endTime;

    @JsonFormat(pattern = "HH:mm", shape = JsonFormat.Shape.STRING)
    @Schema(type = "string", pattern = "HH:mm", example = "09:15", 
            description = "Grace time for late entry - employee marked late only after this time")
    private LocalTime graceInTime;

    @JsonFormat(pattern = "HH:mm", shape = JsonFormat.Shape.STRING)
    @Schema(type = "string", pattern = "HH:mm", example = "17:45", 
            description = "Grace time for early exit - employee marked early exit only before this time")
    private LocalTime graceOutTime;

    @Min(value = 0, message = "Work duration minutes cannot be negative")
    @Schema(description = "Expected work duration in minutes", example = "480")
    private Integer workDurationMins;

    @Min(value = 0, message = "Break duration minutes cannot be negative")
    @Schema(description = "Break duration in minutes", example = "60")
    @Builder.Default
    private Integer breakDurationMins = 0;

    @Min(value = 0, message = "Early in minutes cannot be negative")
    @Schema(description = "Minutes before shift start time that punch-in is allowed. Null means no restriction.", example = "30")
    private Integer earlyInMins;

    @Min(value = 0, message = "Late out minutes cannot be negative")
    @Schema(description = "Minutes after shift end time that punch-out is allowed. Null means no restriction.", example = "60")
    private Integer lateOutMins;

    @Schema(description = "Legacy status field", example = "1")
    private Integer status;

    @Schema(description = "Active status", example = "true")
    @Builder.Default
    private Boolean isActive = true;

    @Schema(description = "True if the shift ends on the next day", example = "false")
    @Builder.Default
    private Boolean isNextDay = false;

    @Schema(description = "True if employees on this shift rotate to another shift on the rotation weekday",
            example = "true")
    @Builder.Default
    private Boolean isRotational = false;

    @Schema(description = "Weekday the rotation runs on. All rotational shifts must share one value.",
            example = "MONDAY",
            allowableValues = {"MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY", "SATURDAY", "SUNDAY"})
    private String rotationWeekday;

    @Schema(description = "Id of the shift an employee on this shift moves to on the rotation weekday",
            example = "5")
    private Integer passesOnToShiftId;
}
