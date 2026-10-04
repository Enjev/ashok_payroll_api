package com.jeevantech.payroll.controller.auth;

import com.jeevantech.payroll.dto.request.tams.PermissionApprovalRequest;
import com.jeevantech.payroll.dto.request.tams.PermissionReportFilterRequest;
import com.jeevantech.payroll.dto.request.tams.PermissionRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.tams.ApproverInfoResponse;
import com.jeevantech.payroll.dto.response.tams.PermissionResponse;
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

@RestController
@RequestMapping("/api/v1/permission")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Permission Management", description = "APIs for managing permission and on-duty requests")
public class PermissionController {

    private final PermissionService permissionService;

    @PostMapping
    @PreAuthorize("hasAuthority('ON_DUTY:APPLY')")
    @Operation(summary = "Apply for permission/OD", description = "Apply for permission or on-duty")
    public ResponseEntity<ApiResponse<PermissionResponse>> applyPermission(
            @Valid @RequestBody PermissionRequest request) {
        PermissionResponse permission = permissionService.applyPermission(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Permission request submitted successfully", permission));
    }

    @PutMapping("/{permId}/approve")
    @PreAuthorize("hasAuthority('ON_DUTY:APPROVE')")
    @Operation(summary = "Approve permission", description = "Approve a permission/OD request")
    public ResponseEntity<ApiResponse<PermissionResponse>> approvePermission(
            @Parameter(description = "Permission ID") @PathVariable("permId") Long permId,
            @Valid @RequestBody PermissionApprovalRequest request) {
        PermissionResponse permission = permissionService.approvePermission(permId, request);
        return ResponseEntity.ok(ApiResponse.success("Permission approved successfully", permission));
    }

    @PutMapping("/{permId}/reject")
    @PreAuthorize("hasAuthority('ON_DUTY:APPROVE')")
    @Operation(summary = "Reject permission", description = "Reject a permission/OD request")
    public ResponseEntity<ApiResponse<PermissionResponse>> rejectPermission(
            @Parameter(description = "Permission ID") @PathVariable("permId") Long permId,
            @Valid @RequestBody PermissionApprovalRequest request) {
        PermissionResponse permission = permissionService.rejectPermission(permId, request);
        return ResponseEntity.ok(ApiResponse.success("Permission rejected", permission));
    }

    @PutMapping("/{permId}/withdraw")
    @PreAuthorize("hasAuthority('ON_DUTY:WITHDRAW')")
    @Operation(summary = "Withdraw permission", description = "Withdraw a pending permission/OD request (employee only)")
    public ResponseEntity<ApiResponse<PermissionResponse>> withdrawPermission(
            @Parameter(description = "Permission ID") @PathVariable("permId") Long permId,
            @Parameter(description = "Employee Number") @RequestParam("empNo") String empNo) {
        PermissionResponse permission = permissionService.withdrawPermission(permId, empNo);
        return ResponseEntity.ok(ApiResponse.success("Permission request withdrawn successfully", permission));
    }

    @GetMapping("/employee/{empNo}")
    @PreAuthorize("hasAnyAuthority('ON_DUTY:VIEW_OWN', 'ON_DUTY:VIEW_ALL')")
    @Operation(summary = "Get permission history", description = "Get permission history for an employee")
    public ResponseEntity<ApiResponse<List<PermissionResponse>>> getPermissionHistory(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo) {
        List<PermissionResponse> permissions = permissionService.getPermissionHistory(empNo);
        return ResponseEntity.ok(ApiResponse.success(permissions));
    }

    @GetMapping("/employee/{empNo}/range")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE_REGISTER:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_TEAM', 'ON_DUTY:VIEW_ALL')")
    @Operation(summary = "Get permissions by date range", description = "Get permissions for a date range")
    public ResponseEntity<ApiResponse<List<PermissionResponse>>> getPermissionByDateRange(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo,
            @Parameter(description = "Start Date") @RequestParam("startDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "End Date") @RequestParam("endDate") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {
        List<PermissionResponse> permissions = permissionService.getPermissionByDateRange(empNo, startDate, endDate);
        return ResponseEntity.ok(ApiResponse.success(permissions));
    }

    @GetMapping("/pending-approvals/{approverEmpNo}")
    @PreAuthorize("hasAuthority('ON_DUTY:APPROVE')")
    @Operation(summary = "Get pending approvals", description = "Get pending permission approvals for an approver")
    public ResponseEntity<ApiResponse<List<PermissionResponse>>> getPendingApprovals(
            @Parameter(description = "Approver Employee Number") @PathVariable("approverEmpNo") String approverEmpNo) {
        List<PermissionResponse> pending = permissionService.getPendingApprovals(approverEmpNo);
        return ResponseEntity.ok(ApiResponse.success(pending));
    }

    @GetMapping("/approvals/{approverEmpNo}")
    @PreAuthorize("hasAuthority('ON_DUTY:APPROVE')")
    @Operation(summary = "Get all approvals", description = "Get all permission approvals (history) for an approver")
    public ResponseEntity<ApiResponse<List<PermissionResponse>>> getAllApprovals(
            @Parameter(description = "Approver Employee Number") @PathVariable("approverEmpNo") String approverEmpNo) {
        List<PermissionResponse> approvals = permissionService.getAllApprovals(approverEmpNo);
        return ResponseEntity.ok(ApiResponse.success(approvals));
    }

    @GetMapping("/report")
    @PreAuthorize("hasAuthority('ON_DUTY:VIEW_ALL')")
    @Operation(summary = "Get permission/on-duty report", description = "Get permission and on-duty records for reporting/dashboard with optional filters")
    public ResponseEntity<ApiResponse<Page<PermissionResponse>>> getPermissionReport(
            @Parameter(description = "Search term for employee name or number") @RequestParam(value = "search", required = false) String search,
            @Parameter(description = "Filter by status") @RequestParam(value = "status", required = false) String status,
            @Parameter(description = "Filter by request type (PERMISSION or ON_DUTY)") @RequestParam(value = "reqType", required = false) String reqType,
            @Parameter(description = "Filter by department ID") @RequestParam(value = "departmentId", required = false) Integer departmentId,
            @Parameter(description = "Start date (yyyy-MM-dd)") @RequestParam(value = "startDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "End date (yyyy-MM-dd)") @RequestParam(value = "endDate", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @PageableDefault(size = 20, sort = "reqDate") Pageable pageable) {
        PermissionReportFilterRequest filter = PermissionReportFilterRequest.builder()
                .search(search)
                .status(status)
                .reqType(reqType)
                .departmentId(departmentId)
                .startDate(startDate)
                .endDate(endDate)
                .build();
        Page<PermissionResponse> report = permissionService.getPermissionReport(filter, pageable);
        return ResponseEntity.ok(ApiResponse.success(report));
    }

    @GetMapping("/{permId}")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE_REGISTER:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_TEAM', 'ON_DUTY:VIEW_ALL')")
    @Operation(summary = "Get permission by ID", description = "Get permission request by ID")
    public ResponseEntity<ApiResponse<PermissionResponse>> getPermissionById(
            @Parameter(description = "Permission ID") @PathVariable("permId") Long permId) {
        PermissionResponse permission = permissionService.getPermissionById(permId);
        return ResponseEntity.ok(ApiResponse.success(permission));
    }

    @GetMapping("/employee/{empNo}/monthly-total")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE_REGISTER:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_TEAM', 'ON_DUTY:VIEW_ALL')")
    @Operation(summary = "Get monthly permission total", description = "Get total approved permission minutes for a month")
    public ResponseEntity<ApiResponse<Integer>> getTotalApprovedPermissionMinutes(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo,
            @Parameter(description = "Year") @RequestParam("year") Integer year,
            @Parameter(description = "Month (1-12)") @RequestParam("month") Integer month) {
        Integer total = permissionService.getTotalApprovedPermissionMinutes(empNo, year, month);
        return ResponseEntity.ok(ApiResponse.success(total));
    }

    @GetMapping("/employee/{empNo}/monthly-count")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE_REGISTER:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_TEAM', 'ON_DUTY:VIEW_ALL')")
    @Operation(summary = "Get monthly permission count", description = "Get count of approved permissions for a month")
    public ResponseEntity<ApiResponse<Long>> countApprovedPermissions(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo,
            @Parameter(description = "Year") @RequestParam("year") Integer year,
            @Parameter(description = "Month (1-12)") @RequestParam("month") Integer month) {
        Long count = permissionService.countApprovedPermissions(empNo, year, month);
        return ResponseEntity.ok(ApiResponse.success(count));
    }

    @GetMapping("/employee/{empNo}/approver-info")
    @PreAuthorize("hasAnyAuthority('ON_DUTY:APPLY', 'ON_DUTY:VIEW_OWN', 'ON_DUTY:VIEW_ALL')")
    @Operation(summary = "Get approver information", description = "Get reporting manager details for pre-filling permission form")
    public ResponseEntity<ApiResponse<ApproverInfoResponse>> getApproverInfo(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo) {
        ApproverInfoResponse approverInfo = permissionService.getApproverInfo(empNo);
        return ResponseEntity.ok(ApiResponse.success(approverInfo));
    }
}
