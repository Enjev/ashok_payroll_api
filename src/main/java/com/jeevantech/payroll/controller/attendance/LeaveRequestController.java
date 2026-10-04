package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.request.tams.LeaveReportFilterRequest;
import com.jeevantech.payroll.dto.request.tams.LeaveApprovalRequest;
import com.jeevantech.payroll.dto.request.tams.LeaveRequestDTO;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.tams.ApproverInfoResponse;
import com.jeevantech.payroll.dto.response.tams.LeaveRequestResponseDTO;
import com.jeevantech.payroll.service.attendance.LeaveRequestService;
import com.jeevantech.payroll.service.auth.PermissionService;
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
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * REST Controller for Leave Request Management
 * 
 * Uses the simplified single-table approach following market standards.
 * This controller provides clean, intuitive APIs for leave management.
 */
@RestController
@RequestMapping("/api/v1/leave-requests")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Leave Requests", description = "APIs for managing employee leave requests")
public class LeaveRequestController {

    private final LeaveRequestService leaveRequestService;
    private final PermissionService permissionService;

    // ==================== Apply Leave ====================

    @PostMapping
    @PreAuthorize("hasAuthority('LEAVE:APPLY')")
    @Operation(summary = "Apply for leave", description = "Submit a new leave application with date range and leave type")
    public ResponseEntity<ApiResponse<LeaveRequestResponseDTO>> applyLeave(
            @Valid @RequestBody LeaveRequestDTO request) {
        LeaveRequestResponseDTO leaveRequest = leaveRequestService.applyLeave(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Leave application submitted successfully", leaveRequest));
    }

    @GetMapping("/calculate-days")
    @PreAuthorize("hasAuthority('LEAVE:APPLY')")
    @Operation(summary = "Calculate leave days", description = "Working days charged for a range (week-offs and public holidays excluded); the same method apply uses")
    public ResponseEntity<ApiResponse<LeaveRequestService.LeaveDaysResponse>> calculateDays(
            @RequestParam String empNo,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to,
            @RequestParam(defaultValue = "FULL") String fromPortion,
            @RequestParam(defaultValue = "FULL") String toPortion) {
        return ResponseEntity.ok(ApiResponse.success("Leave days calculated",
                leaveRequestService.previewLeaveDays(empNo, from, to, fromPortion, toPortion)));
    }

    // ==================== Get Leave Reports (Organization-wide) ====================

    @GetMapping
    @PreAuthorize("hasAnyAuthority('LEAVE:VIEW_ALL', 'LEAVE:APPROVE')")
    @Operation(summary = "Get leave requests report (via Query Params)", description = "Retrieve leave requests with optional filters for HR/Admin")
    public ResponseEntity<ApiResponse<Page<LeaveRequestResponseDTO>>> getAllLeaves(
            @Parameter(description = "Search term for employee name") @RequestParam(value = "search", required = false) String search,
            @Parameter(description = "Filter by status") @RequestParam(value = "status", required = false) String status,
            @Parameter(description = "Filter by department ID") @RequestParam(value = "departmentId", required = false) Integer departmentId,
            @Parameter(description = "Filter by branch ID") @RequestParam(value = "branchId", required = false) Integer branchId,
            @RequestParam(value = "fromDate", required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate fromDate,
            @RequestParam(value = "toDate", required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate toDate,
            @PageableDefault(size = 20, sort = "fromDate") Pageable pageable) {
        Page<LeaveRequestResponseDTO> report = leaveRequestService.getAllLeaves(search, status, departmentId, branchId, fromDate, toDate, pageable);
        return ResponseEntity.ok(ApiResponse.success(report));
    }

    @PostMapping("/report")
    @PreAuthorize("hasAnyAuthority('LEAVE_REPORT:VIEW_ALL', 'LEAVE:VIEW_ALL', 'LEAVE:APPROVE')")
    @Operation(summary = "Get leave requests report (via POST Body)", description = "Retrieve leave requests with complex filters (recommended for reports)")
    public ResponseEntity<ApiResponse<Page<LeaveRequestResponseDTO>>> getLeaveReport(
            @Valid @RequestBody LeaveReportFilterRequest filter,
            @PageableDefault(size = 20, sort = "fromDate") Pageable pageable) {
        Page<LeaveRequestResponseDTO> report = leaveRequestService.getLeaveReport(filter, pageable);
        return ResponseEntity.ok(ApiResponse.success(report));
    }

    @GetMapping("/report/summary")
    @PreAuthorize("hasAnyAuthority('LEAVE_REPORT:VIEW_ALL', 'LEAVE:VIEW_ALL', 'LEAVE:APPROVE')")
    @Operation(summary = "Leave report totals", description = "Counts over ALL rows matching the report filters (same filters as GET /leave-requests)")
    public ResponseEntity<ApiResponse<com.jeevantech.payroll.dto.response.tams.LeaveReportSummaryResponse>> getLeaveReportSummary(
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "departmentId", required = false) Integer departmentId,
            @RequestParam(value = "branchId", required = false) Integer branchId,
            @RequestParam(value = "fromDate", required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate fromDate,
            @RequestParam(value = "toDate", required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate toDate) {
        return ResponseEntity.ok(ApiResponse.success(
                leaveRequestService.getLeaveReportSummary(search, status, departmentId, branchId, fromDate, toDate)));
    }

    @GetMapping("/report/export")
    @PreAuthorize("hasAnyAuthority('LEAVE_REPORT:EXPORT', 'LEAVE_REPORT:VIEW_ALL', 'LEAVE:VIEW_ALL', 'LEAVE:APPROVE')")
    @Operation(summary = "Leave report export data", description = "Every row matching the report filters (read in chunks on the server, bounded by a safety limit reported in the response)")
    public ResponseEntity<ApiResponse<com.jeevantech.payroll.dto.response.tams.LeaveReportExportResponse>> exportLeaveReport(
            @RequestParam(value = "search", required = false) String search,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "departmentId", required = false) Integer departmentId,
            @RequestParam(value = "branchId", required = false) Integer branchId,
            @RequestParam(value = "fromDate", required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate fromDate,
            @RequestParam(value = "toDate", required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate toDate) {
        return ResponseEntity.ok(ApiResponse.success(
                leaveRequestService.exportLeaveReport(search, status, departmentId, branchId, fromDate, toDate)));
    }

    // ==================== Get Leave Request ====================

    @GetMapping("/{leaveRequestId}")
    @PreAuthorize("hasAnyAuthority('LEAVE:VIEW_OWN', 'LEAVE:VIEW_ALL')")
    @Operation(summary = "Get leave request by ID", description = "Retrieve details of a specific leave request")
    public ResponseEntity<ApiResponse<LeaveRequestResponseDTO>> getLeaveRequestById(
            @Parameter(description = "Leave Request ID") @PathVariable("leaveRequestId") Long leaveRequestId) {
        LeaveRequestResponseDTO leaveRequest = leaveRequestService.getLeaveRequestById(leaveRequestId);
        return ResponseEntity.ok(ApiResponse.success(leaveRequest));
    }

    // ==================== Approve/Reject/Cancel ====================

    @PutMapping("/{leaveRequestId}/approve")
    @PreAuthorize("hasAuthority('LEAVE:APPROVE')")
    @Operation(summary = "Approve leave request", description = "Approve a pending leave request")
    public ResponseEntity<ApiResponse<LeaveRequestResponseDTO>> approveLeave(
            @Parameter(description = "Leave Request ID") @PathVariable("leaveRequestId") Long leaveRequestId,
            @Valid @RequestBody LeaveApprovalRequest request) {
        LeaveRequestResponseDTO leaveRequest = leaveRequestService.approveLeave(leaveRequestId, request);
        return ResponseEntity.ok(ApiResponse.success("Leave approved successfully", leaveRequest));
    }

    @PutMapping("/{leaveRequestId}/reject")
    @PreAuthorize("hasAuthority('LEAVE:APPROVE')")
    @Operation(summary = "Reject leave request", description = "Reject a pending leave request")
    public ResponseEntity<ApiResponse<LeaveRequestResponseDTO>> rejectLeave(
            @Parameter(description = "Leave Request ID") @PathVariable("leaveRequestId") Long leaveRequestId,
            @Valid @RequestBody LeaveApprovalRequest request) {
        LeaveRequestResponseDTO leaveRequest = leaveRequestService.rejectLeave(leaveRequestId, request);
        return ResponseEntity.ok(ApiResponse.success("Leave rejected", leaveRequest));
    }

    @PutMapping("/{leaveRequestId}/cancel")
    @PreAuthorize("hasAuthority('LEAVE:WITHDRAW')")
    @Operation(summary = "Cancel leave request", description = "Cancel a pending or approved leave request")
    public ResponseEntity<ApiResponse<LeaveRequestResponseDTO>> cancelLeave(
            @Parameter(description = "Leave Request ID") @PathVariable("leaveRequestId") Long leaveRequestId,
            @Parameter(hidden = true) @org.springframework.security.core.annotation.AuthenticationPrincipal org.springframework.security.core.userdetails.UserDetails userDetails) {
        String loggedInEmpNo = userDetails.getUsername();
        LeaveRequestResponseDTO leaveRequest = leaveRequestService.cancelLeave(leaveRequestId, loggedInEmpNo);
        return ResponseEntity.ok(ApiResponse.success("Leave cancelled successfully", leaveRequest));
    }

    @PutMapping("/{leaveRequestId}/withdraw")
    @PreAuthorize("hasAuthority('LEAVE:WITHDRAW')")
    @Operation(summary = "Withdraw leave request", description = "Withdraw a pending leave request (employee only)")
    public ResponseEntity<ApiResponse<LeaveRequestResponseDTO>> withdrawLeave(
            @Parameter(description = "Leave Request ID") @PathVariable("leaveRequestId") Long leaveRequestId,
            @Parameter(description = "Employee Number") @RequestParam("empNo") String empNo) {
        LeaveRequestResponseDTO leaveRequest = leaveRequestService.withdrawLeave(leaveRequestId, empNo);
        return ResponseEntity.ok(ApiResponse.success("Leave request withdrawn successfully", leaveRequest));
    }

    // ==================== Employee Leave History ====================

    @GetMapping("/employee/{empNo}")
    @PreAuthorize("hasAnyAuthority('LEAVE:VIEW_OWN', 'LEAVE:VIEW_ALL')")
    @Operation(summary = "Get leave history", description = "Retrieve leave requests for an employee with optional filters")
    public ResponseEntity<ApiResponse<Page<LeaveRequestResponseDTO>>> getLeaveHistory(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo,
            @Parameter(description = "Filter by status") @RequestParam(value = "status", required = false) String status,
            @Parameter(description = "Filter by leave type ID") @RequestParam(value = "leaveTypeId", required = false) Integer leaveTypeId,
            @Parameter(description = "Filter by leave type name") @RequestParam(value = "leaveType", required = false) String leaveType,
            @Parameter(description = "Filter from date (yyyy-MM-dd)") @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "Filter to date (yyyy-MM-dd)") @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @Parameter(description = "Search name or reason") @RequestParam(value = "search", required = false) String search,
            @PageableDefault(size = 20, sort = "fromDate") Pageable pageable) {
        Page<LeaveRequestResponseDTO> history = leaveRequestService.getLeaveHistory(empNo, status, leaveTypeId, leaveType, startDate, endDate, search, pageable);
        return ResponseEntity.ok(ApiResponse.success(history));
    }

    @GetMapping("/employee/{empNo}/paginated")
    @PreAuthorize("hasAnyAuthority('LEAVE:VIEW_OWN', 'LEAVE:VIEW_ALL')")
    @Operation(summary = "Get leave history (paginated)", description = "Retrieve paginated leave requests for an employee")
    public ResponseEntity<ApiResponse<Page<LeaveRequestResponseDTO>>> getLeaveHistoryPaginated(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo,
            @PageableDefault(size = 10, sort = "fromDate") Pageable pageable) {
        Page<LeaveRequestResponseDTO> history = leaveRequestService.getLeaveHistoryPaginated(empNo, pageable);
        return ResponseEntity.ok(ApiResponse.success(history));
    }

    @GetMapping("/employee/{empNo}/date-range")
    @PreAuthorize("hasAnyAuthority('LEAVE:VIEW_ALL', 'LEAVE:ADMIN')")
    @Operation(summary = "Get leaves by date range", description = "Retrieve leave requests for an employee within a date range")
    public ResponseEntity<ApiResponse<List<LeaveRequestResponseDTO>>> getLeavesByDateRange(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo,
            @Parameter(description = "Start Date (yyyy-MM-dd)") @RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "End Date (yyyy-MM-dd)") @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        List<LeaveRequestResponseDTO> leaves = leaveRequestService.getLeavesByDateRange(empNo, startDate, endDate);
        return ResponseEntity.ok(ApiResponse.success(leaves));
    }

    @GetMapping("/employee/{empNo}/upcoming")
    @PreAuthorize("hasAnyAuthority('LEAVE:VIEW_ALL', 'LEAVE:ADMIN')")
    @Operation(summary = "Get upcoming leaves", description = "Retrieve upcoming approved leaves for an employee")
    public ResponseEntity<ApiResponse<List<LeaveRequestResponseDTO>>> getUpcomingLeaves(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo) {
        List<LeaveRequestResponseDTO> leaves = leaveRequestService.getUpcomingLeaves(empNo);
        return ResponseEntity.ok(ApiResponse.success(leaves));
    }

    @GetMapping("/team/{managerEmpNo}")
    @PreAuthorize("hasAnyAuthority('LEAVE:VIEW_TEAM', 'LEAVE:APPROVE')")
    @Operation(summary = "Get team leave history", description = "Retrieve leave requests for all employees reporting to a manager")
    public ResponseEntity<ApiResponse<List<LeaveRequestResponseDTO>>> getTeamLeaveHistory(
            @Parameter(description = "Manager Employee Number") @PathVariable("managerEmpNo") String managerEmpNo,
            @Parameter(description = "Filter by status") @RequestParam(value = "status", required = false) String status,
            @Parameter(description = "Filter by leave type ID") @RequestParam(value = "leaveTypeId", required = false) Integer leaveTypeId,
            @Parameter(description = "Filter by leave type name") @RequestParam(value = "leaveType", required = false) String leaveType,
            @Parameter(description = "Filter from date (yyyy-MM-dd)") @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "Filter to date (yyyy-MM-dd)") @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @Parameter(description = "Search name or reason") @RequestParam(value = "search", required = false) String search) {
        List<LeaveRequestResponseDTO> history = leaveRequestService.getTeamLeaveHistory(managerEmpNo, status, leaveTypeId, leaveType, startDate, endDate, search);
        return ResponseEntity.ok(ApiResponse.success(history));
    }


    // ==================== Approval Queue ====================

    @GetMapping("/pending-approvals/{approverEmpNo}")
    @PreAuthorize("hasAuthority('LEAVE:APPROVE')")
    @Operation(summary = "Get pending approvals", description = "Retrieve all pending leave requests for an approver")
    public ResponseEntity<ApiResponse<List<LeaveRequestResponseDTO>>> getPendingApprovals(
            @Parameter(description = "Approver Employee Number") @PathVariable("approverEmpNo") String approverEmpNo,
            @Parameter(hidden = true) @org.springframework.security.core.annotation.AuthenticationPrincipal org.springframework.security.core.userdetails.UserDetails userDetails) {

        // String loggedInEmpNo = userDetails.getUsername();
        // if (!approverEmpNo.equals(loggedInEmpNo)) {
        // throw new ValidationException("You can only view your own pending
        // approvals");
        // }

        List<LeaveRequestResponseDTO> pending = leaveRequestService.getPendingApprovals(approverEmpNo);
        return ResponseEntity.ok(ApiResponse.success(pending));
    }

    @GetMapping("/approvals/{approverEmpNo}")
    @PreAuthorize("hasAuthority('LEAVE:APPROVE')")
    @Operation(summary = "Get all approvals", description = "Retrieve all leave requests (active and history) for an approver with optional filters")
    public ResponseEntity<ApiResponse<List<LeaveRequestResponseDTO>>> getApprovals(
            @Parameter(description = "Approver Employee Number") @PathVariable("approverEmpNo") String approverEmpNo,
            @Parameter(description = "Filter by department ID") @RequestParam(value = "departmentId", required = false) Integer departmentId,
            @Parameter(description = "Filter from date (yyyy-MM-dd)") @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "Filter to date (yyyy-MM-dd)") @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @Parameter(description = "Search employee name or no") @RequestParam(value = "search", required = false) String search,
            @Parameter(description = "Filter by leave type ID") @RequestParam(value = "leaveTypeId", required = false) Integer leaveTypeId) {
        List<LeaveRequestResponseDTO> approvals = leaveRequestService.getAllApprovalsFiltered(approverEmpNo, departmentId, startDate, endDate, search, leaveTypeId);
        return ResponseEntity.ok(ApiResponse.success(approvals));
    }

    // ==================== Utility Endpoints ====================

    @GetMapping("/employee/{empNo}/on-leave")
    @PreAuthorize("hasAnyAuthority('LEAVE:VIEW_OWN', 'LEAVE:VIEW_ALL', 'ATTENDANCE:VIEW_ALL')")
    @Operation(summary = "Check if employee is on leave", description = "Check if an employee is on approved leave on a specific date")
    public ResponseEntity<ApiResponse<Boolean>> isEmployeeOnLeave(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo,
            @Parameter(description = "Date to check (yyyy-MM-dd)") @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        boolean onLeave = leaveRequestService.isEmployeeOnLeave(empNo, date);
        String message = onLeave ? "Employee is on leave" : "Employee is not on leave";
        return ResponseEntity.ok(ApiResponse.success(message, onLeave));
    }

    @GetMapping("/employee/{empNo}/approver-info")
    @PreAuthorize("hasAnyAuthority('LEAVE:APPLY', 'LEAVE:VIEW_OWN', 'LEAVE:VIEW_ALL')")
    @Operation(summary = "Get approver information", description = "Get reporting manager details for pre-filling leave application form")
    public ResponseEntity<ApiResponse<ApproverInfoResponse>> getApproverInfo(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo) {
        ApproverInfoResponse approverInfo = permissionService.getApproverInfo(empNo);
        return ResponseEntity.ok(ApiResponse.success(approverInfo));
    }
}
