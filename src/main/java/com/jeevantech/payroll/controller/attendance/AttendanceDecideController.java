package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.request.tams.AttendanceDecideBulkRequest;
import com.jeevantech.payroll.dto.request.tams.AttendanceDecideRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.tams.AttendanceDecideResponse;
import com.jeevantech.payroll.service.attendance.AttendanceDecideService;
import com.jeevantech.payroll.service.attendance.CorrectionSessionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import com.jeevantech.payroll.service.attendance.CorrectionOrphanRepair;
import com.jeevantech.payroll.service.attendance.IrregularityScoring;
import java.util.List;

@RestController
@RequestMapping("/api/v1/attendance/decide")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Attendance Decide", description = "APIs for admin to review and decide on flagged attendance records before they reach the register")
public class AttendanceDecideController {

    private final AttendanceDecideService decideService;
    private final CorrectionSessionService correctionSessionService;
    private final CorrectionOrphanRepair orphanRepair;

    // ── GET: Employees ranked by correction irregularities ──

    @GetMapping("/irregularity-ranking")
    @PreAuthorize("hasAuthority('ATTENDANCE_CORRECTION:VIEW_ALL')")
    @Operation(summary = "Rank employees by attendance irregularities",
               description = "Missed in/out, anomaly, unmatched punch, insufficient hours, late in and early out, "
                       + "weighted per occurrence and shown against the employee's working days")
    public ResponseEntity<ApiResponse<List<IrregularityScoring.Ranked>>> getIrregularityRanking(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(defaultValue = "0") int limit) {
        List<IrregularityScoring.Ranked> ranking = decideService.getIrregularityRanking(
                startDate, endDate, search, branchId, divisionId, departmentId, designationId, categoryId, limit);
        return ResponseEntity.ok(ApiResponse.success(
                "Ranked " + ranking.size() + " employee(s)", ranking));
    }

    // ── POST: Repair flagged days that have no correction to act on ──

    @PostMapping("/repair-orphans")
    @PreAuthorize("hasAuthority('ATTENDANCE_CORRECTION:APPROVE')")
    @Operation(summary = "Repair days flagged for action that have no correction",
               description = "Lists (apply=false, the default) or repairs days whose attendance record needs action "
                       + "but that have no pending or edited correction, which blocks finalising the month. "
                       + "Existing corrections are never rewritten.")
    public ResponseEntity<ApiResponse<CorrectionOrphanRepair.Report>> repairOrphans(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "false") boolean apply) {
        CorrectionOrphanRepair.Report report = orphanRepair.run(startDate, endDate, apply);
        return ResponseEntity.ok(ApiResponse.success(
                (apply ? "Repaired " : "Found ") + report.days() + " day(s) for " + report.employees() + " employee(s)", report));
    }

    // ── GET: Pending records (awaiting decision) ──

    @GetMapping("/pending")
    @PreAuthorize("hasAuthority('ATTENDANCE_CORRECTION:VIEW_ALL')")
    @Operation(summary = "Get pending decide records",
               description = "Fetch all flagged attendance records awaiting admin decision, with optional filters")
    public ResponseEntity<ApiResponse<List<AttendanceDecideResponse>>> getPendingRecords(
            @Parameter(description = "Start date") @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "End date") @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @Parameter(description = "Search term for empName or empNo") @RequestParam(required = false) String search,
            @Parameter(description = "Branch ID filter") @RequestParam(required = false) Integer branchId,
            @Parameter(description = "Division ID filter") @RequestParam(required = false) Integer divisionId,
            @Parameter(description = "Department ID filter") @RequestParam(required = false) Integer departmentId,
            @Parameter(description = "Designation ID filter") @RequestParam(required = false) Integer designationId,
            @Parameter(description = "Category ID filter") @RequestParam(required = false) Integer categoryId) {

        List<AttendanceDecideResponse> records = correctionSessionService.withSessions(decideService.getPendingRecords(
                startDate, endDate, search, branchId, divisionId, departmentId, designationId, categoryId));
        return ResponseEntity.ok(ApiResponse.success(
                "Fetched " + records.size() + " pending record(s)", records));
    }

    // ── GET: History (all decided records) ──

    @GetMapping("/history")
    @PreAuthorize("hasAuthority('ATTENDANCE_CORRECTION:VIEW_ALL')")
    @Operation(summary = "Get decide history",
               description = "Fetch all decided (approved/edited/rejected) records for audit")
    public ResponseEntity<ApiResponse<?>> getHistory(
            @Parameter(description = "Start date") @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "End date") @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @Parameter(description = "Search term for empName or empNo") @RequestParam(required = false) String search,
            @Parameter(description = "Branch ID filter") @RequestParam(required = false) Integer branchId,
            @Parameter(description = "Division ID filter") @RequestParam(required = false) Integer divisionId,
            @Parameter(description = "Department ID filter") @RequestParam(required = false) Integer departmentId,
            @Parameter(description = "Designation ID filter") @RequestParam(required = false) Integer designationId,
            @Parameter(description = "Category ID filter") @RequestParam(required = false) Integer categoryId,
            @Parameter(description = "1-based page of employee-days; omit for the full list") @RequestParam(required = false) Integer page,
            @Parameter(description = "Employee-days per page (max 100)") @RequestParam(required = false, defaultValue = "20") int size,
            @Parameter(description = "Only days that can belong on the overtime approvals screen (unpaged list only)")
            @RequestParam(required = false, defaultValue = "false") boolean otOnly) {

        if (page != null) {
            var paged = decideService.getHistoryPage(startDate, endDate, search, branchId, divisionId,
                    departmentId, designationId, categoryId, page, size);
            correctionSessionService.withSessions(paged.content());
            return ResponseEntity.ok(ApiResponse.success(
                    "Fetched " + paged.content().size() + " historical record(s) of " + paged.totalElements() + " day(s)", paged));
        }

        List<AttendanceDecideResponse> records = correctionSessionService.withSessions(decideService.getHistoryRecords(
                startDate, endDate, search, branchId, divisionId, departmentId, designationId, categoryId, otOnly));
        return ResponseEntity.ok(ApiResponse.success(
                "Fetched " + records.size() + " historical record(s)", records));
    }

    // ── PUT: Approve single record ──

    @PutMapping("/{decideId}/approve")
    @Operation(summary = "Approve a decide record",
               description = "Approve the flagged record as-is; original values are pushed to the attendance register")
    @PreAuthorize("hasAuthority('ATTENDANCE_CORRECTION:APPROVE')")
    public ResponseEntity<ApiResponse<AttendanceDecideResponse>> approve(
            @Parameter(description = "Decide record ID") @PathVariable Long decideId,
            @Parameter(description = "Optional admin remarks") @RequestParam(required = false) String adminRemarks) {

        AttendanceDecideResponse result = decideService.approve(decideId, adminRemarks);
        return ResponseEntity.ok(ApiResponse.success("Record approved successfully", result));
    }

    // ── PUT: Edit single record ──

    @PutMapping("/{decideId}/edit")
    @PreAuthorize("hasAuthority('ATTENDANCE_CORRECTION:UPDATE')")
    @Operation(summary = "Edit a decide record",
               description = "Override punch times, overtime, or status. The record moves to EDITED state and awaits admin approval.")
    public ResponseEntity<ApiResponse<AttendanceDecideResponse>> edit(
            @Parameter(description = "Decide record ID") @PathVariable Long decideId,
            @RequestBody AttendanceDecideRequest request) {

        request.setDecideId(decideId);
        AttendanceDecideResponse result = decideService.edit(decideId, request);
        return ResponseEntity.ok(ApiResponse.success("Record edited successfully — awaiting approval", result));
    }

    // ── PUT: Reject single record ──

    @PutMapping("/{decideId}/reject")
    @Operation(summary = "Reject a decide record",
               description = "Reject the flagged record; it will be hidden from the attendance register")
    @PreAuthorize("hasAuthority('ATTENDANCE_CORRECTION:APPROVE')")
    public ResponseEntity<ApiResponse<AttendanceDecideResponse>> reject(
            @Parameter(description = "Decide record ID") @PathVariable Long decideId,
            @Parameter(description = "Optional admin remarks") @RequestParam(required = false) String adminRemarks) {

        AttendanceDecideResponse result = decideService.reject(decideId, adminRemarks);
        return ResponseEntity.ok(ApiResponse.success("Record rejected successfully", result));
    }

    // ── PUT: Bulk approve ──

    @PutMapping("/bulk-approve")
    @Operation(summary = "Bulk approve decide records",
               description = "Approve multiple flagged records at once; original values pushed to register for each")
    @PreAuthorize("hasAuthority('ATTENDANCE_CORRECTION:APPROVE')")
    public ResponseEntity<ApiResponse<List<AttendanceDecideResponse>>> bulkApprove(
            @RequestBody AttendanceDecideBulkRequest request) {

        List<AttendanceDecideResponse> results = decideService.bulkApprove(
                request.getDecideIds(), request.getAdminRemarks());
        return ResponseEntity.ok(ApiResponse.success(
                "Bulk approved " + results.size() + " record(s)", results));
    }

    // ── PUT: Bulk reject ──

    @PutMapping("/bulk-reject")
    @Operation(summary = "Bulk reject decide records",
               description = "Reject multiple flagged records at once; they will be hidden from the register")
    @PreAuthorize("hasAuthority('ATTENDANCE_CORRECTION:APPROVE')")
    public ResponseEntity<ApiResponse<List<AttendanceDecideResponse>>> bulkReject(
            @RequestBody AttendanceDecideBulkRequest request) {

        List<AttendanceDecideResponse> results = decideService.bulkReject(
                request.getDecideIds(), request.getAdminRemarks());
        return ResponseEntity.ok(ApiResponse.success(
                "Bulk rejected " + results.size() + " record(s)", results));
    }

    // ── PUT: Revert single record ──

    @PutMapping("/{decideId}/revert")
    @PreAuthorize("hasAuthority('ATTENDANCE_CORRECTION:APPROVE')")
    @Operation(summary = "Revert a decide record to pending",
               description = "Revert an already decided record back to PENDING status")
    public ResponseEntity<ApiResponse<AttendanceDecideResponse>> revert(
            @Parameter(description = "Decide record ID") @PathVariable Long decideId) {

        AttendanceDecideResponse result = decideService.revert(decideId);
        return ResponseEntity.ok(ApiResponse.success("Record reverted to pending successfully", result));
    }

    // ── PUT: Bulk edit ──

    @PutMapping("/bulk-edit")
    @PreAuthorize("hasAuthority('ATTENDANCE_CORRECTION:UPDATE')")
    @Operation(summary = "Bulk edit decide records",
               description = "Apply identical edits (e.g. status) to multiple flagged records at once")
    public ResponseEntity<ApiResponse<List<AttendanceDecideResponse>>> bulkEdit(
            @RequestBody AttendanceDecideRequest request) {

        List<AttendanceDecideResponse> results = decideService.bulkEdit(request.getDecideIds(), request);
        return ResponseEntity.ok(ApiResponse.success(
                "Bulk edited " + results.size() + " record(s)", results));
    }
}
