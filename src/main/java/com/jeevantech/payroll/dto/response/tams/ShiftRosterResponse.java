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

    @Schema(description = "Department name", example = "Quality Control")
    private String departmentName;

    @Schema(description = "Division name", example = "Spinning")
    private String divisionName;

    @Schema(description = "Designation name", example = "Supervisor")
    private String designationName;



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

    @Schema(description = "MANUAL if HR assigned this row, ROTATION if the rotation job wrote it", example = "ROTATION")
    private String source;

    @Schema(description = "True if this employee is pinned to the shift and skipped by the rotation job", example = "false")
    private Boolean isLocked;

    @Schema(description = "True if the assigned shift is part of the rotation loop", example = "true")
    private Boolean shiftIsRotational;

    @Schema(description = "Salary Category ID", example = "1")
    private Integer salaryCategoryId;

    @Schema(description = "Salary Category Name", example = "Staff")
    private String salaryCategoryName;
}

