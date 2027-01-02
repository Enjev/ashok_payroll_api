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

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Response object for an attendance decide staging record")
public class AttendanceDecideResponse {

    @Schema(description = "Staging record ID", example = "1")
    private Long decideId;

    @Schema(description = "Linked daily summary ID", example = "42")
    private Long summaryId;

    @Schema(description = "Employee number", example = "EMP001")
    private String empNo;

    @Schema(description = "Employee name", example = "John Doe")
    private String empName;

    @Schema(description = "Branch ID", example = "1")
    private Integer branchId;

    @Schema(description = "Branch name", example = "Chennai Head Office")
    private String branchName;

    @Schema(description = "Attendance anchor date", example = "2024-12-25")
    private LocalDate attendDate;

    @Schema(description = "Shift name", example = "General Shift")
    private String shiftName;

    // ── Original values ──

    @Schema(description = "Original first punch-in time")
    private LocalTime originalInTime;

    @Schema(description = "Original last punch-out time")
    private LocalTime originalOutTime;

    @Schema(description = "Original overtime minutes calculated by system", example = "90")
    private Integer originalOtMins;

    @Schema(description = "Original total work hours", example = "9.5")
    private BigDecimal originalWorkHours;

    @Schema(description = "Original attendance status", example = "PRESENT")
    private String originalStatus;

    // ── Admin decided values ──

    @Schema(description = "Admin-overwritten punch-in time")
    private LocalTime decidedInTime;

    @Schema(description = "Admin-overwritten punch-out time")
    private LocalTime decidedOutTime;

    @Schema(description = "Admin-overwritten overtime minutes", example = "60")
    private Integer decidedOtMins;

    @Schema(description = "Admin-overwritten work hours", example = "8.5")
    private BigDecimal decidedWorkHours;

    @Schema(description = "Admin-overwritten status", example = "PRESENT")
    private String decidedStatus;

    // ── Flag & decision ──

    @Schema(description = "Why flagged: EARLY_IN, EARLY_OUT, LATE_IN, LATE_OUT, MISSED_IN, MISSED_OUT, OT_ABOVE_THRESHOLD, SPLIT_SESSIONS, HOLIDAY_PUNCH, WEEKOFF_PUNCH, ANOMALY")
    private String flagType;

    @Schema(description = "Decision: PENDING, APPROVED, EDITED, REJECTED")
    private String decision;

    @Schema(description = "emp_no of HR admin who decided")
    private String decidedBy;

    @Schema(description = "Timestamp when decision was made")
    private LocalDateTime decidedAt;

    @Schema(description = "Admin remarks")
    private String adminRemarks;

    @Schema(description = "Record created timestamp")
    private LocalDateTime createdDateTime;

    @Schema(description = "Record last updated timestamp")
    private LocalDateTime updatedDateTime;

    // ── OT approval gate ──

    @Schema(description = "Status of the overtime request this correction raised: PENDING, APPROVED, "
            + "REJECTED, WITHDRAWN, or null when the day's OT has never been raised for approval",
            example = "PENDING")
    private String otApprovalStatus;

    @Schema(description = "emp_overtime.overtime_id of the request raised for this day's OT", example = "12")
    private Long otRequestId;

    @Schema(description = "OT minutes the overtime approver has signed off, and therefore the only "
            + "minutes that are payable for this day", example = "0")
    private Integer otApprovedMins;

    @Schema(description = "The employee's salary category", example = "Staff")
    private String salaryCategoryName;

    @Schema(description = "False when the salary category earns no overtime on a working day of this "
            + "date. Weekly-off and holiday work may still carry overtime.", example = "true")
    private Boolean categoryEarnsOvertime;

    // ── Work sessions: the stints the day's taps show (see WorkSessions) ──

    @Schema(description = "The day's work sessions in time order. More than one means the time between "
            + "them was not counted as work. A session with no outTime has no punch-out.")
    private java.util.List<WorkSessionView> sessions;

    @Schema(description = "The day's stints as HR entered them, or null when it was not decided by stint")
    private java.util.List<com.jeevantech.payroll.service.attendance.AttendanceStint> decidedStints;

    @Schema(description = "True when this date is corrected stint by stint", example = "true")
    private Boolean stintCorrection;

    @Schema(description = "Minutes inside the day's work sessions, before the shift break", example = "551")
    private Integer workedMins;

    @Schema(description = "Minutes from the day's first punch-in to its last punch-out", example = "1104")
    private Integer spanMins;

    @Schema(description = "Minutes of the span outside every work session, not counted as work", example = "294")
    private Integer unworkedGapMins;

    @Schema(description = "The shift's expected work minutes, for recomputing overtime", example = "480")
    private Integer expectedWorkMins;

    @Schema(description = "The shift's break minutes, deducted once from the worked minutes", example = "60")
    private Integer breakMins;

    @Schema(description = "The day's shift start, shown to the reviewer for reference", example = "09:00:00")
    private java.time.LocalTime shiftStartTime;

    @Schema(description = "The day's shift end, shown to the reviewer for reference", example = "18:00:00")
    private java.time.LocalTime shiftEndTime;

    @Schema(description = "Employee's department, for the reviewer", example = "Production")
    private String departmentName;

    @Schema(description = "Employee's designation, for the reviewer", example = "Operator")
    private String designationName;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "One stint at work")
    public static class WorkSessionView {
        @Schema(description = "Punch-in of this stint, or null when it has none")
        private LocalDateTime inTime;
        @Schema(description = "Punch-out of this stint, or null when it has none")
        private LocalDateTime outTime;
        @Schema(description = "Minutes of this stint; 0 when it is not closed", example = "551")
        private Integer minutes;
    }
}
