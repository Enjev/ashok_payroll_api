package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.request.tams.AttendanceDecideBulkRequest;
import com.jeevantech.payroll.dto.request.tams.AttendanceDecideRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.tams.AttendanceDecideResponse;
import com.jeevantech.payroll.service.attendance.AttendanceDecideService;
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
import java.util.List;

@RestController
@RequestMapping("/api/v1/attendance/decide")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Attendance Decide", description = "APIs for admin to review and decide on flagged attendance records before they reach the register")
public class AttendanceDecideController {

    private final AttendanceDecideService decideService;

    // ── GET: Pending records (awaiting decision) ──

    @GetMapping("/pending")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:ADMIN', 'ATTENDANCE:VIEW_ALL')")
    @Operation(summary = "Get pending decide records",
               description = "Fetch all flagged attendance records awaiting admin decision, with optional filters")
    public ResponseEntity<ApiResponse<List<AttendanceDecideResponse>>> getPendingRecords(
            @Parameter(description = "Start date") @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "End date") @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @Parameter(description = "Branch ID filter") @RequestParam(required = false) Integer branchId,
            @Parameter(description = "Department ID filter") @RequestParam(required = false) Integer departmentId,
            @Parameter(description = "Designation ID filter") @RequestParam(required = false) Integer designationId,
            @Parameter(description = "Category ID filter") @RequestParam(required = false) Integer categoryId) {

        List<AttendanceDecideResponse> records = decideService.getPendingRecords(
                startDate, endDate, branchId, departmentId, designationId, categoryId);
        return ResponseEntity.ok(ApiResponse.success(
                "Fetched " + records.size() + " pending record(s)", records));
    }

    // ── GET: History (all decided records) ──

    @GetMapping("/history")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:ADMIN', 'ATTENDANCE:VIEW_ALL')")
    @Operation(summary = "Get decide history",
               description = "Fetch all decided (approved/edited/rejected) records for audit")
    public ResponseEntity<ApiResponse<List<AttendanceDecideResponse>>> getHistory(
            @Parameter(description = "Start date") @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "End date") @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @Parameter(description = "Branch ID filter") @RequestParam(required = false) Integer branchId,
            @Parameter(description = "Department ID filter") @RequestParam(required = false) Integer departmentId,
            @Parameter(description = "Designation ID filter") @RequestParam(required = false) Integer designationId,
            @Parameter(description = "Category ID filter") @RequestParam(required = false) Integer categoryId) {

        List<AttendanceDecideResponse> records = decideService.getHistoryRecords(
                startDate, endDate, branchId, departmentId, designationId, categoryId);
        return ResponseEntity.ok(ApiResponse.success(
                "Fetched " + records.size() + " historical record(s)", records));
    }

    // ── PUT: Approve single record ──

    @PutMapping("/{decideId}/approve")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:ADMIN', 'ATTENDANCE:VIEW_ALL')")
    @Operation(summary = "Approve a decide record",
               description = "Approve the flagged record as-is; original values are pushed to the attendance register")
    public ResponseEntity<ApiResponse<AttendanceDecideResponse>> approve(
            @Parameter(description = "Decide record ID") @PathVariable Long decideId,
            @Parameter(description = "Optional admin remarks") @RequestParam(required = false) String adminRemarks) {

        AttendanceDecideResponse result = decideService.approve(decideId, adminRemarks);
        return ResponseEntity.ok(ApiResponse.success("Record approved successfully", result));
    }

    // ── PUT: Edit & approve single record ──

    @PutMapping("/{decideId}/edit")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:ADMIN', 'ATTENDANCE:VIEW_ALL')")
    @Operation(summary = "Edit and approve a decide record",
               description = "Admin overrides punch times, overtime, or status; edited values replace the originals in the register")
    public ResponseEntity<ApiResponse<AttendanceDecideResponse>> edit(
            @Parameter(description = "Decide record ID") @PathVariable Long decideId,
            @RequestBody AttendanceDecideRequest request) {

        request.setDecideId(decideId);
        AttendanceDecideResponse result = decideService.edit(decideId, request);
        return ResponseEntity.ok(ApiResponse.success("Record edited and approved successfully", result));
    }

    // ── PUT: Reject single record ──

    @PutMapping("/{decideId}/reject")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:ADMIN', 'ATTENDANCE:VIEW_ALL')")
    @Operation(summary = "Reject a decide record",
               description = "Reject the flagged record; it will be hidden from the attendance register")
    public ResponseEntity<ApiResponse<AttendanceDecideResponse>> reject(
            @Parameter(description = "Decide record ID") @PathVariable Long decideId,
            @Parameter(description = "Optional admin remarks") @RequestParam(required = false) String adminRemarks) {

        AttendanceDecideResponse result = decideService.reject(decideId, adminRemarks);
        return ResponseEntity.ok(ApiResponse.success("Record rejected successfully", result));
    }

    // ── PUT: Bulk approve ──

    @PutMapping("/bulk-approve")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:ADMIN', 'ATTENDANCE:VIEW_ALL')")
    @Operation(summary = "Bulk approve decide records",
               description = "Approve multiple flagged records at once; original values pushed to register for each")
    public ResponseEntity<ApiResponse<List<AttendanceDecideResponse>>> bulkApprove(
            @RequestBody AttendanceDecideBulkRequest request) {

        List<AttendanceDecideResponse> results = decideService.bulkApprove(
                request.getDecideIds(), request.getAdminRemarks());
        return ResponseEntity.ok(ApiResponse.success(
                "Bulk approved " + results.size() + " record(s)", results));
    }

    // ── PUT: Bulk reject ──

    @PutMapping("/bulk-reject")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:ADMIN', 'ATTENDANCE:VIEW_ALL')")
    @Operation(summary = "Bulk reject decide records",
               description = "Reject multiple flagged records at once; they will be hidden from the register")
    public ResponseEntity<ApiResponse<List<AttendanceDecideResponse>>> bulkReject(
            @RequestBody AttendanceDecideBulkRequest request) {

        List<AttendanceDecideResponse> results = decideService.bulkReject(
                request.getDecideIds(), request.getAdminRemarks());
        return ResponseEntity.ok(ApiResponse.success(
                "Bulk rejected " + results.size() + " record(s)", results));
    }
}
