package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Response object for shift roster details")
public class ShiftRosterResponse {

    @Schema(description = "Roster ID", example = "1")
    private Integer rosterId;

    @Schema(description = "Employee number", example = "EMP001")
    private String empNo;

    @Schema(description = "Employee name", example = "John Doe")
    private String empName;

    @Schema(description = "Shift ID", example = "1")
    private Integer shiftId;

    @Schema(description = "Shift code", example = "SHIFT-GEN")
    private String shiftCode;

    @Schema(description = "Shift name", example = "General Shift")
    private String shiftName;

    @Schema(description = "Shift start time", example = "09:00")
    private LocalTime shiftStartTime;

    @Schema(description = "Shift end time", example = "18:00")
    private LocalTime shiftEndTime;

    @Schema(description = "Branch ID", example = "1")
    private Integer branchId;

    @Schema(description = "Branch name", example = "Chennai Head Office")
    private String branchName;

    @Schema(description = "Effective from date", example = "2024-01-01")
    private LocalDate effectiveFrom;

    @Schema(description = "Effective to date", example = "2024-12-31")
    private LocalDate effectiveTo;

    @Schema(description = "Created timestamp")
    private LocalDateTime createdDateTime;

    @Schema(description = "Updated timestamp")
    private LocalDateTime updatedDateTime;

    @Schema(description = "Employee mobile number", example = "9876543210")
    private String mobileNo;
}

