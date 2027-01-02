package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Response object for daily attendance summary")
public class AttendanceSummaryResponse {

    @Schema(description = "Summary ID", example = "1")
    private Long summaryId;

    @Schema(description = "Employee number", example = "EMP001")
    private String empNo;

    @Schema(description = "Employee name", example = "John Doe")
    private String empName;

    @Schema(description = "Branch ID", example = "1")
    private Integer branchId;

    @Schema(description = "Branch name", example = "Chennai Head Office")
    private String branchName;

    @Schema(description = "Attendance date", example = "2024-12-25")
    private LocalDate attendDate;

    @Schema(description = "Shift ID", example = "1")
    private Integer shiftId;

    @Schema(description = "Shift name", example = "General Shift")
    private String shiftName;

    @Schema(description = "Shift start time", example = "09:00")
    private LocalTime shiftStartTime;

    @Schema(description = "Shift end time", example = "18:00")
    private LocalTime shiftEndTime;

    @Schema(description = "First in punch time", example = "09:05")
    private LocalTime firstInTime;

    @Schema(description = "Last out punch time", example = "18:30")
    private LocalTime lastOutTime;
    /** The stints of a split or stint-corrected day; null for an ordinary day. */
    private List<com.jeevantech.payroll.service.attendance.AttendanceStint> stints;

    @Schema(description = "Total work hours", example = "9.25")
    private BigDecimal totalWorkHours;

    @Schema(description = "Attendance status", example = "PRESENT")
    private String status;

    @Schema(description = "Detailed attendance status with grace period calculations")
    private DetailedAttendanceStatusDTO detailedStatus;

    @Schema(description = "Late entry flag", example = "false")
    private Boolean isLateEntry;

    @Schema(description = "Early exit flag", example = "false")
    private Boolean isEarlyExit;

    @Schema(description = "Overtime minutes", example = "30")
    private Integer overtimeMins;

    @Schema(description = "Permission minutes reflected in summary", example = "60")
    private Integer permissionMins;

    @Schema(description = "On duty minutes reflected in summary", example = "480")
    private Integer onDutyMins;

    @Schema(description = "On duty client location", example = "Client Site A")
    private String onDutyLocation;

    @Schema(description = "True if this record needs HR attention (MISSED_IN/OUT, worked on leave/holiday/weekoff)")
    private Boolean requiresAction;

    @Schema(description = "Action type: MISSED_IN | MISSED_OUT | WORKED_ON_LEAVE | WORKED_ON_HOLIDAY | WORKED_ON_WEEKOFF")
    private String actionType;

    @Schema(description = "True once HR has resolved this record")
    private Boolean isResolved;

    @Schema(description = "Punch records")
    private List<PunchRecord> punches;

    @Schema(description = "Updated timestamp")
    private LocalDateTime updatedDateTime;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "Individual punch record")
    public static class PunchRecord {

        @Schema(description = "Punch ID", example = "1")
        private Long punchId;

        @Schema(description = "Punch time", example = "2024-12-25T09:05:00")
        private LocalDateTime punchTime;

        @Schema(description = "Punch direction", example = "IN")
        private String punchDirection;

        @Schema(description = "Shift ID", example = "1")
        private Integer shiftId;

        @Schema(description = "Shift name", example = "General-1")
        private String shiftName;

        @Schema(description = "Device ID", example = "BIO-001")
        private String deviceId;

        @Schema(description = "Punch location", example = "Main Entrance")
        private String punchLocation;
    }
}


