package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.request.tams.OvertimeApprovalRequest;
import com.jeevantech.payroll.dto.request.tams.OvertimeReportFilterRequest;
import com.jeevantech.payroll.dto.request.tams.OvertimeRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.tams.ApproverInfoResponse;
import com.jeevantech.payroll.dto.response.tams.OvertimeDayContextResponse;
import com.jeevantech.payroll.dto.response.tams.OvertimeReportExportResponse;
import com.jeevantech.payroll.dto.response.tams.OvertimeReportSummaryResponse;
import com.jeevantech.payroll.dto.response.tams.OvertimeResponse;
import com.jeevantech.payroll.dto.response.tams.OvertimeApprovalRowResponse;
import com.jeevantech.payroll.service.attendance.OvertimeApprovalQueueService;
import com.jeevantech.payroll.service.attendance.OvertimeService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/overtime")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Overtime Management", description = "APIs for managing overtime requests and approvals")
public class OvertimeController {

    private final OvertimeService overtimeService;
    private final OvertimeApprovalQueueService approvalQueueService;

    @PostMapping
    @PreAuthorize("hasAuthority('OVERTIME:APPLY')")
    @Operation(summary = "Create OT request", description = "Create a new overtime request")
    public ResponseEntity<ApiResponse<OvertimeResponse>> createOvertimeRequest(
            @Valid @RequestBody OvertimeRequest request) {
        OvertimeResponse overtime = overtimeService.createOvertimeRequest(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Overtime request created successfully", overtime));
    }

    @GetMapping("/day-context")
    @PreAuthorize("hasAuthority('OVERTIME:APPLY')")
    @Operation(summary = "Day context for manual OT",
            description = "Shift, punches, eligibility and existing overtime for an employee-day, to pre-fill a manual overtime entry")
    public ResponseEntity<ApiResponse<OvertimeDayContextResponse>> getDayContext(
            @Parameter(description = "Employee Number") @RequestParam("empNo") String empNo,
            @Parameter(description = "Overtime date") @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(ApiResponse.success(overtimeService.getDayContext(empNo, date)));
    }

    @PutMapping("/{overtimeId}/approve")
    @PreAuthorize("hasAuthority('OVERTIME:APPROVE')")
    @Operation(summary = "Approve OT", description = "Approve an overtime request")
    public ResponseEntity<ApiResponse<OvertimeResponse>> approveOvertime(
            @Parameter(description = "Overtime ID") @PathVariable("overtimeId") Long overtimeId,
            @Valid @RequestBody OvertimeApprovalRequest request) {
        OvertimeResponse overtime = overtimeService.approveOvertime(overtimeId, request);
        return ResponseEntity.ok(ApiResponse.success("Overtime approved successfully", overtime));
    }

    @PutMapping("/{overtimeId}/reject")
    @PreAuthorize("hasAuthority('OVERTIME:APPROVE')")
    @Operation(summary = "Reject OT", description = "Reject an overtime request")
    public ResponseEntity<ApiResponse<OvertimeResponse>> rejectOvertime(
            @Parameter(description = "Overtime ID") @PathVariable("overtimeId") Long overtimeId,
            @Valid @RequestBody OvertimeApprovalRequest request) {
        OvertimeResponse overtime = overtimeService.rejectOvertime(overtimeId, request);
        return ResponseEntity.ok(ApiResponse.success("Overtime rejected", overtime));
    }

    @GetMapping("/employee/{empNo}")
    @PreAuthorize("hasAnyAuthority('OVERTIME:VIEW_OWN', 'OVERTIME:VIEW_ALL')")
    @Operation(summary = "Get employee OT", description = "Get overtime history for an employee")
    public ResponseEntity<ApiResponse<List<OvertimeResponse>>> getOvertimeByEmployee(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo) {
        List<OvertimeResponse> overtimes = overtimeService.getOvertimeByEmployee(empNo);
        return ResponseEntity.ok(ApiResponse.success(overtimes));
    }

    @GetMapping("/employee/{empNo}/range")
    @PreAuthorize("hasAnyAuthority('OVERTIME:VIEW_OWN', 'OVERTIME:VIEW_ALL')")
    @Operation(summary = "Get OT by date range", description = "Get overtime for a date range")
    public ResponseEntity<ApiResponse<List<OvertimeResponse>>> getOvertimeByDateRange(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo,
            @Parameter(description = "Start Date") @RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "End Date") @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        List<OvertimeResponse> overtimes = overtimeService.getOvertimeByDateRange(empNo, startDate, endDate);
        return ResponseEntity.ok(ApiResponse.success(overtimes));
    }

    @GetMapping("/pending-approvals/{approverEmpNo}")
    @PreAuthorize("hasAuthority('OVERTIME:APPROVE')")
    @Operation(summary = "Get pending approvals", description = "Get pending overtime approvals for an approver")
    public ResponseEntity<ApiResponse<List<OvertimeResponse>>> getPendingApprovals(
            @Parameter(description = "Approver Employee Number") @PathVariable("approverEmpNo") String approverEmpNo,
            Authentication authentication) {
        List<OvertimeResponse> pending = canViewAllOvertime(authentication)
                ? overtimeService.getAllPendingApprovals()
                : overtimeService.getPendingApprovals(approverEmpNo);
        return ResponseEntity.ok(ApiResponse.success(pending));
    }

    @GetMapping("/approvals/{approverEmpNo}")
    @PreAuthorize("hasAuthority('OVERTIME:APPROVE')")
    @Operation(summary = "Get all approvals", description = "Get all overtime approvals for an approver (history)")
    public ResponseEntity<ApiResponse<List<OvertimeResponse>>> getAllApprovals(
            @Parameter(description = "Approver Employee Number") @PathVariable("approverEmpNo") String approverEmpNo,
            Authentication authentication) {
        List<OvertimeResponse> approvals = canViewAllOvertime(authentication)
                ? overtimeService.getAllApprovalHistory()
                : overtimeService.getAllApprovals(approverEmpNo);
        return ResponseEntity.ok(ApiResponse.success(approvals));
    }

    @GetMapping("/approval-queue/pending")
    @PreAuthorize("hasAuthority('OVERTIME:APPROVE')")
    @Operation(summary = "Overtime approvals: pending tab",
            description = "Overtime requests awaiting approval and attendance corrections that carry overtime, "
                    + "merged to one row per employee-day and already filtered")
    public ResponseEntity<ApiResponse<List<OvertimeApprovalRowResponse>>> getPendingQueue(
            @RequestParam("approverEmpNo") String approverEmpNo,
            @RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) Integer accommodationId,
            Authentication authentication) {
        var filter = new OvertimeApprovalQueueService.Filter(startDate, endDate, search, branchId, divisionId,
                departmentId, designationId, categoryId, gender, accommodationId);
        return ResponseEntity.ok(ApiResponse.success(
                approvalQueueService.pending(filter, queueViewer(approverEmpNo, authentication))));
    }

    @GetMapping("/approval-queue/history")
    @PreAuthorize("hasAuthority('OVERTIME:APPROVE')")
    @Operation(summary = "Overtime approvals: history tab",
            description = "Overtime requests and decided attendance corrections with overtime, merged to one row "
                    + "per employee-day and already filtered")
    public ResponseEntity<ApiResponse<List<OvertimeApprovalRowResponse>>> getHistoryQueue(
            @RequestParam("approverEmpNo") String approverEmpNo,
            @RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) Integer accommodationId,
            Authentication authentication) {
        var filter = new OvertimeApprovalQueueService.Filter(startDate, endDate, search, branchId, divisionId,
                departmentId, designationId, categoryId, gender, accommodationId);
        return ResponseEntity.ok(ApiResponse.success(
                approvalQueueService.history(filter, queueViewer(approverEmpNo, authentication))));
    }

    /** Corrections are shown only to those who could already open Attendance Correction. */
    private static OvertimeApprovalQueueService.Viewer queueViewer(String approverEmpNo, Authentication authentication) {
        boolean corrections = authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ATTENDANCE_CORRECTION:VIEW_ALL".equals(a.getAuthority()));
        return new OvertimeApprovalQueueService.Viewer(approverEmpNo, canViewAllOvertime(authentication), corrections);
    }

    /** Holders of OVERTIME:VIEW_ALL see every request, not only the ones assigned to them. */
    private static boolean canViewAllOvertime(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "OVERTIME:VIEW_ALL".equals(a.getAuthority()));
    }

    @GetMapping("/report")
    @PreAuthorize("hasAnyAuthority('OVERTIME_REPORT:VIEW_ALL', 'OVERTIME:VIEW_ALL')")
    @Operation(summary = "Get overtime report", description = "Get overtime records for reporting/dashboard with optional filters")
    public ResponseEntity<ApiResponse<Page<OvertimeResponse>>> getOvertimeReport(
            @Parameter(description = "Search term for employee name or number") @RequestParam(value = "search", required = false) String search,
            @Parameter(description = "Filter by status") @RequestParam(value = "status", required = false) String status,
            @Parameter(description = "Filter by division ID") @RequestParam(value = "divisionId", required = false) Integer divisionId,
            @Parameter(description = "Filter by department ID") @RequestParam(value = "departmentId", required = false) Integer departmentId,
            @Parameter(description = "Filter by designation ID") @RequestParam(value = "designationId", required = false) Integer designationId,
            @Parameter(description = "Filter by branch ID") @RequestParam(value = "branchId", required = false) Integer branchId,
            @Parameter(description = "Start date (yyyy-MM-dd)") @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "End date (yyyy-MM-dd)") @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @PageableDefault(size = 20) Pageable pageable) {
        OvertimeReportFilterRequest filter = OvertimeReportFilterRequest.builder()
                .search(search)
                .status(status)
                .divisionId(divisionId)
                .departmentId(departmentId)
                .designationId(designationId)
                .branchId(branchId)
                .startDate(startDate)
                .endDate(endDate)
                .build();
        Page<OvertimeResponse> report = overtimeService.getOvertimeReport(filter, pageable);
        return ResponseEntity.ok(ApiResponse.success(report));
    }

    private static OvertimeReportFilterRequest reportFilter(String search, String status, Integer divisionId,
            Integer departmentId, Integer designationId, Integer branchId, LocalDate startDate, LocalDate endDate) {
        return OvertimeReportFilterRequest.builder()
                .search(search).status(status).divisionId(divisionId).departmentId(departmentId)
                .designationId(designationId).branchId(branchId).startDate(startDate).endDate(endDate)
                .build();
    }

    @GetMapping("/report/summary")
    @PreAuthorize("hasAnyAuthority('OVERTIME_REPORT:VIEW_ALL', 'OVERTIME:VIEW_ALL')")
    @Operation(summary = "Overtime report totals", description = "Counts and hours over ALL rows matching the report filters (same filters as /report)")
    public ResponseEntity<ApiResponse<OvertimeReportSummaryResponse>> getOvertimeReportSummary(
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "divisionId", required = false) Integer divisionId,
            @RequestParam(value = "departmentId", required = false) Integer departmentId,
            @RequestParam(value = "designationId", required = false) Integer designationId,
            @RequestParam(value = "branchId", required = false) Integer branchId,
            @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ResponseEntity.ok(ApiResponse.success(overtimeService.getOvertimeReportSummary(
                reportFilter(search, status, divisionId, departmentId, designationId, branchId, startDate, endDate))));
    }

    @GetMapping("/report/export")
    @PreAuthorize("hasAnyAuthority('OVERTIME_REPORT:EXPORT', 'OVERTIME_REPORT:VIEW_ALL', 'OVERTIME:EXPORT', 'OVERTIME:VIEW_ALL')")
    @Operation(summary = "Overtime report export data", description = "Every row matching the report filters (read in chunks on the server, bounded by a safety limit that is reported in the response)")
    public ResponseEntity<ApiResponse<OvertimeReportExportResponse>> exportOvertimeReport(
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "divisionId", required = false) Integer divisionId,
            @RequestParam(value = "departmentId", required = false) Integer departmentId,
            @RequestParam(value = "designationId", required = false) Integer designationId,
            @RequestParam(value = "branchId", required = false) Integer branchId,
            @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return ResponseEntity.ok(ApiResponse.success(overtimeService.exportOvertimeReport(
                reportFilter(search, status, divisionId, departmentId, designationId, branchId, startDate, endDate))));
    }

    @GetMapping("/{overtimeId}")
    @PreAuthorize("hasAnyAuthority('OVERTIME:VIEW_OWN', 'OVERTIME:VIEW_ALL')")
    @Operation(summary = "Get OT by ID", description = "Get overtime request by ID")
    public ResponseEntity<ApiResponse<OvertimeResponse>> getOvertimeById(
            @Parameter(description = "Overtime ID") @PathVariable("overtimeId") Long overtimeId) {
        OvertimeResponse overtime = overtimeService.getOvertimeById(overtimeId);
        return ResponseEntity.ok(ApiResponse.success(overtime));
    }

    @GetMapping("/employee/{empNo}/total")
    @PreAuthorize("hasAnyAuthority('OVERTIME:VIEW_OWN', 'OVERTIME:VIEW_ALL')")
    @Operation(summary = "Get total approved OT", description = "Get total approved overtime minutes for a period")
    public ResponseEntity<ApiResponse<Integer>> getTotalApprovedOvertimeMinutes(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo,
            @Parameter(description = "Start Date") @RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "End Date") @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        Integer total = overtimeService.getTotalApprovedOvertimeMinutes(empNo, startDate, endDate);
        return ResponseEntity.ok(ApiResponse.success(total));
    }

    @PutMapping("/{overtimeId}/withdraw")
    @PreAuthorize("hasAuthority('OVERTIME:WITHDRAW')")
    @Operation(summary = "Withdraw overtime", description = "Withdraw a pending overtime request (employee only)")
    public ResponseEntity<ApiResponse<OvertimeResponse>> withdrawOvertime(
            @Parameter(description = "Overtime ID") @PathVariable("overtimeId") Long overtimeId,
            @Parameter(description = "Employee Number") @RequestParam("empNo") String empNo) {
        OvertimeResponse overtime = overtimeService.withdrawOvertime(overtimeId, empNo);
        return ResponseEntity.ok(ApiResponse.success("Overtime request withdrawn successfully", overtime));
    }

    @GetMapping("/employee/{empNo}/approver-info")
    @PreAuthorize("hasAnyAuthority('OVERTIME:APPLY', 'OVERTIME:VIEW_OWN', 'OVERTIME:VIEW_ALL')")
    @Operation(summary = "Get approver information", description = "Get reporting manager details for pre-filling overtime form")
    public ResponseEntity<ApiResponse<ApproverInfoResponse>> getApproverInfo(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo) {
        ApproverInfoResponse approverInfo = overtimeService.getApproverInfo(empNo);
        return ResponseEntity.ok(ApiResponse.success(approverInfo));
    }

    @DeleteMapping("/{overtimeId}")
    @PreAuthorize("hasAnyAuthority('OVERTIME:APPROVE', 'OVERTIME:DELETE')")
    @Operation(summary = "Delete OT", description = "Delete an overtime request")
    public ResponseEntity<ApiResponse<Void>> deleteOvertime(
            @Parameter(description = "Overtime ID") @PathVariable("overtimeId") Long overtimeId) {
        overtimeService.deleteOvertime(overtimeId);
        return ResponseEntity.ok(ApiResponse.success("Overtime request deleted successfully", null));
    }

    @PostMapping("/delete-batch")
    @PreAuthorize("hasAnyAuthority('OVERTIME:APPROVE', 'OVERTIME:DELETE')")
    @Operation(summary = "Delete OT Batch", description = "Delete multiple overtime requests")
    public ResponseEntity<ApiResponse<Integer>> deleteOvertimeBatch(
            @RequestBody List<Long> overtimeIds) {
        int count = overtimeService.deleteOvertimeBatch(overtimeIds);
        return ResponseEntity.ok(ApiResponse.success("Deleted " + count + " overtime request(s)", count));
    }
}
