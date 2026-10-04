package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.request.tams.PunchRequest;
import com.jeevantech.payroll.dto.request.tams.ShiftRosterRequest;
import com.jeevantech.payroll.dto.request.tams.ConfirmPunchRequest;
import com.jeevantech.payroll.dto.request.tams.OverwritePunchRequest;
import com.jeevantech.payroll.dto.request.tams.ManualAttendanceRequest;
import com.jeevantech.payroll.dto.request.tams.PunchValidationRequest;
import com.jeevantech.payroll.dto.request.tams.FacePunchRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.tams.AttendanceSummaryResponse;
import com.jeevantech.payroll.dto.response.tams.ManualPunchRequestResponse;
import com.jeevantech.payroll.dto.response.tams.ShiftRosterResponse;
import com.jeevantech.payroll.dto.response.tams.PunchValidationResponse;
import com.jeevantech.payroll.service.attendance.AttendanceService;
import com.jeevantech.payroll.service.attendance.AttendanceDeviceService;
import com.jeevantech.payroll.service.attendance.ManualPunchApprovalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/attendance")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Attendance Management", description = "APIs for managing attendance, punches, and shift rosters")
public class AttendanceController {

    private final AttendanceService attendanceService;
    private final AttendanceDeviceService deviceService;
    private final ManualPunchApprovalService manualPunchApprovalService;

    // ==================== Shift Roster APIs ====================

    @PostMapping("/roster")
    @PreAuthorize("hasAnyAuthority('SHIFT:ASSIGN', 'SHIFT:CREATE')")
    @Operation(summary = "Assign shift roster", description = "Assign a shift roster to an employee")
    public ResponseEntity<ApiResponse<ShiftRosterResponse>> assignShiftRoster(
            @Valid @RequestBody ShiftRosterRequest request) {
        ShiftRosterResponse roster = attendanceService.assignShiftRoster(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Shift roster assigned successfully", roster));
    }

    @GetMapping("/roster/{empNo}/current")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_TEAM')")
    @Operation(summary = "Get current shift roster", description = "Get current shift roster for an employee")
    public ResponseEntity<ApiResponse<ShiftRosterResponse>> getCurrentShiftRoster(
            @Parameter(description = "Employee Number") @PathVariable String empNo) {
        ShiftRosterResponse roster = attendanceService.getCurrentShiftRoster(empNo);
        return ResponseEntity.ok(ApiResponse.success(roster));
    }

    @GetMapping("/roster/{empNo}/history")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_TEAM')")
    @Operation(summary = "Get shift roster history", description = "Get shift roster history for an employee")
    public ResponseEntity<ApiResponse<List<ShiftRosterResponse>>> getShiftRosterHistory(
            @Parameter(description = "Employee Number") @PathVariable String empNo) {
        List<ShiftRosterResponse> history = attendanceService.getShiftRosterHistory(empNo);
        return ResponseEntity.ok(ApiResponse.success(history));
    }

    // ==================== Punch APIs ====================

    @PostMapping("/punch")
    @PreAuthorize("hasAuthority('ATTENDANCE:APPLY')")
    @Operation(summary = "Record punch", description = "Record an attendance punch (IN/OUT)")
    public ResponseEntity<ApiResponse<AttendanceSummaryResponse>> recordPunch(
            @Valid @RequestBody PunchRequest request) {
        AttendanceSummaryResponse summary = attendanceService.recordPunch(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Punch recorded successfully", summary));
    }

    @DeleteMapping("/punch/{punchId}")
    @PreAuthorize("hasAuthority('ATTENDANCE:DELETE')")
    @Operation(summary = "Delete punch", description = "Delete an attendance punch")
    public ResponseEntity<ApiResponse<AttendanceSummaryResponse>> deletePunch(
            @Parameter(description = "Punch ID") @PathVariable Long punchId) {
        AttendanceSummaryResponse summary = attendanceService.deletePunch(punchId);
        return ResponseEntity.ok(ApiResponse.success("Punch deleted successfully", summary));
    }

    @PostMapping("/punch/overwrite")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:UPDATE', 'ATTENDANCE:APPLY')")
    @Operation(summary = "Overwrite punches", description = "Atomically replace all punches on a given date with a new IN and OUT punch. A reason is mandatory and the overwrite (who, when, old punches, new IN/OUT, reason) is audited.")
    public ResponseEntity<ApiResponse<AttendanceSummaryResponse>> overwritePunches(
            @Valid @RequestBody OverwritePunchRequest request) {
        AttendanceSummaryResponse summary = attendanceService.overwritePunches(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Punches overwritten successfully", summary));
    }

    @PostMapping("/punch/validate")
    @PreAuthorize("hasAuthority('ATTENDANCE:APPLY')")
    @Operation(summary = "Validate punch", description = "Validate punch for conflicts (approved leave, holiday, weekoff)")
    public ResponseEntity<ApiResponse<PunchValidationResponse>> validatePunch(
            @RequestBody PunchValidationRequest request) {
        PunchValidationResponse validation = attendanceService.validatePunchConflicts(request.getEmpNo(), request.getPunchDate(), request.getPunchDirection(), request.getPunchTime());
        return ResponseEntity.ok(ApiResponse.success(validation));
    }

    @PostMapping("/punch/confirm")
    @PreAuthorize("hasAuthority('ATTENDANCE:APPLY')")
    @Operation(summary = "Confirm punch with leave cancellation", description = "Confirm punch after validation and optionally cancel leave")
    public ResponseEntity<ApiResponse<AttendanceSummaryResponse>> confirmPunch(
            @Valid @RequestBody ConfirmPunchRequest request) {
        AttendanceSummaryResponse summary = attendanceService.confirmPunch(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Punch confirmed and recorded successfully", summary));
    }

    // ==================== Attendance Summary APIs ====================

    @PostMapping("/summary/manual-entry")
    @Operation(summary = "Manual attendance entry (submits for approval)",
            description = "Raises a manual punch request that becomes attendance only once approved. "
                    + "Kept for older clients; new callers use POST /api/v1/attendance/manual-punch-requests")
    @PreAuthorize("hasAuthority('ATTENDANCE_REGISTER:UPDATE')")
    public ResponseEntity<ApiResponse<ManualPunchRequestResponse>> recordManualAttendance(
            @Valid @RequestBody ManualAttendanceRequest request, Authentication authentication) {
        // A manual entry no longer applies directly. Routing this path through the request as
        // well means an older client cannot skip approval by calling the endpoint it always used.
        ManualPunchRequestResponse pending = manualPunchApprovalService.createRequest(
                request, ManualPunchApprovalController.currentActor(authentication));
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.success("Manual punch submitted for approval", pending));
    }

    @GetMapping("/summary/{empNo}")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_TEAM')")
    @Operation(summary = "Get daily summary", description = "Get attendance summary for a specific date")
    public ResponseEntity<ApiResponse<AttendanceSummaryResponse>> getDailySummary(
            @Parameter(description = "Employee Number") @PathVariable String empNo,
            @Parameter(description = "Date (YYYY-MM-DD)") @RequestParam 
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        AttendanceSummaryResponse summary = attendanceService.getDailySummary(empNo, date);
        return ResponseEntity.ok(ApiResponse.success(summary));
    }

    @GetMapping("/monthly/{empNo}")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_TEAM')")
    @Operation(summary = "Get monthly attendance", description = "Get monthly attendance for an employee")
    public ResponseEntity<ApiResponse<List<AttendanceSummaryResponse>>> getMonthlyAttendance(
            @Parameter(description = "Employee Number") @PathVariable String empNo,
            @Parameter(description = "Year") @RequestParam Integer year,
            @Parameter(description = "Month (1-12)") @RequestParam Integer month) {
        List<AttendanceSummaryResponse> attendance = attendanceService.getMonthlyAttendance(empNo, year, month);
        return ResponseEntity.ok(ApiResponse.success(attendance));
    }

    @GetMapping("/range/{empNo}")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_TEAM')")
    @Operation(summary = "Get attendance by date range", description = "Get attendance for a date range")
    public ResponseEntity<ApiResponse<List<AttendanceSummaryResponse>>> getAttendanceByDateRange(
            @Parameter(description = "Employee Number") @PathVariable String empNo,
            @Parameter(description = "Start Date") @RequestParam 
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "End Date") @RequestParam 
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        List<AttendanceSummaryResponse> attendance = attendanceService.getAttendanceByDateRange(empNo, startDate, endDate);
        return ResponseEntity.ok(ApiResponse.success(attendance));
    }

    @GetMapping("/all/range")
    @PreAuthorize("hasAuthority('ATTENDANCE_REGISTER:VIEW_ALL')")
    @Operation(summary = "Get all attendance by date range", description = "Get attendance for all employees in a date range")
    public ResponseEntity<ApiResponse<List<AttendanceSummaryResponse>>> getAllAttendanceByDateRange(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId) {
        
        List<AttendanceSummaryResponse> responses = attendanceService.getAllEmployeeAttendanceByDateRange(
                startDate, endDate, departmentId, designationId, categoryId, branchId, divisionId);
        return ResponseEntity.ok(ApiResponse.success("Attendance retrieved successfully", responses));
    }

    @GetMapping("/reporting/range/{empNo}")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_TEAM', 'ATTENDANCE_REGISTER:VIEW_ALL')")
    @Operation(summary = "Get reporting team attendance by date range", description = "Get attendance for employees reporting to the specific manager in a date range")
    public ResponseEntity<ApiResponse<List<AttendanceSummaryResponse>>> getReportingEmployeeAttendanceByDateRange(
            @Parameter(description = "Manager Employee Number") @PathVariable String empNo,
            @Parameter(description = "Start Date") @RequestParam 
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "End Date") @RequestParam 
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @Parameter(description = "Department ID") @RequestParam(required = false) Integer departmentId,
            @Parameter(description = "Designation ID") @RequestParam(required = false) Integer designationId,
            @Parameter(description = "Category ID") @RequestParam(required = false) Integer categoryId,
            @Parameter(description = "Branch ID") @RequestParam(required = false) Integer branchId,
            @Parameter(description = "Division ID") @RequestParam(required = false) Integer divisionId) {
        List<AttendanceSummaryResponse> attendance = attendanceService.getAttendanceForReportingEmployeesByDateRange(empNo, startDate, endDate, departmentId, designationId, categoryId, branchId, divisionId);
        return ResponseEntity.ok(ApiResponse.success(attendance));
    }

    @PostMapping("/summary/{empNo}/process")
    @PreAuthorize("hasAuthority('ATTENDANCE_REGISTER:UPDATE')")
    @Operation(summary = "Process daily summary", description = "Reprocess daily attendance summary")
    public ResponseEntity<ApiResponse<AttendanceSummaryResponse>> processDailySummary(
            @Parameter(description = "Employee Number") @PathVariable String empNo,
            @Parameter(description = "Date") @RequestParam 
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        AttendanceSummaryResponse summary = attendanceService.processDailySummary(empNo, date);
        return ResponseEntity.ok(ApiResponse.success("Daily summary processed successfully", summary));
    }

    // ==================== Face Recognition Punch (Server-to-Server) ====================

    @PostMapping("/punch/face")
    @Operation(summary = "Record face punch", description = "Record a punch from face recognition system (server-to-server call from Face API)")
    @PreAuthorize("hasAuthority('DEVICE_KIOSK')")
    public ResponseEntity<ApiResponse<AttendanceSummaryResponse>> recordFacePunch(
            @Valid @RequestBody FacePunchRequest request) {
        AttendanceSummaryResponse summary = deviceService.recordFacePunch(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Face punch recorded successfully", summary));
    }
}

