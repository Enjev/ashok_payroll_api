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

    @Schema(description = "Minutes after shift end time that punch-out is allowed. Null = no restriction.", example = "60")
    private Integer lateOutMins;

    @Schema(description = "Legacy status field", example = "1")
    private Integer status;

    @Schema(description = "Active status", example = "true")
    private Boolean isActive;

    @Schema(description = "True if the shift ends on the next day", example = "false")
    private Boolean isNextDay;

    @Schema(description = "True if employees on this shift rotate away on the rotation weekday", example = "true")
    private Boolean isRotational;

    @Schema(description = "Weekday the rotation runs on", example = "MONDAY")
    private String rotationWeekday;

    @Schema(description = "Id of the shift this shift passes its employees on to", example = "5")
    private Integer passesOnToShiftId;

    @Schema(description = "Code of the shift this shift passes its employees on to", example = "FS")
    private String passesOnToShiftCode;

    @Schema(description = "Name of the shift this shift passes its employees on to", example = "Shift-3")
    private String passesOnToShiftName;

    private String createdBy;
    private LocalDateTime createdDateTime;
    private String updatedBy;
    private LocalDateTime updatedDateTime;
}
