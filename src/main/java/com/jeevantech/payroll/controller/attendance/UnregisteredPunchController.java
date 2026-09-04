package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.request.tams.ManualMapPunchRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.tams.ReconcileResultResponse;
import com.jeevantech.payroll.dto.response.tams.UnregisteredEmployeeSummaryResponse;
import com.jeevantech.payroll.dto.response.tams.UnregisteredPunchResponse;
import com.jeevantech.payroll.service.attendance.UnregisteredPunchService;
import com.jeevantech.payroll.exception.ValidationException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/v1/attendance/unregistered-punches")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Unregistered Punch Staging", description = "Manage and reconcile staged punches from unenrolled employees")
public class UnregisteredPunchController {

    private final UnregisteredPunchService unregisteredPunchService;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:VIEW', 'ATTENDANCE_DEVICE:VIEW', 'ROLE_ADMIN', 'ROLE_SUPER_ADMIN')")
    @Operation(summary = "List staged unregistered punches", description = "Paginated list of staged punches with status and code filters")
    public ResponseEntity<ApiResponse<PagedResponse<UnregisteredPunchResponse>>> getUnregisteredPunches(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String employeeCode,
            @PageableDefault(size = 20) Pageable pageable) {

        Page<UnregisteredPunchResponse> page = unregisteredPunchService.getUnregisteredPunches(status, employeeCode, pageable);
        return ResponseEntity.ok(ApiResponse.success("Unregistered punches retrieved successfully", PagedResponse.from(page)));
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:VIEW', 'ATTENDANCE_DEVICE:VIEW', 'ROLE_ADMIN', 'ROLE_SUPER_ADMIN')")
    @Operation(summary = "Unregistered employee summary", description = "Summary of pending punches grouped by employee code with auto-match indicators")
    public ResponseEntity<ApiResponse<List<UnregisteredEmployeeSummaryResponse>>> getUnregisteredSummary() {
        List<UnregisteredEmployeeSummaryResponse> summary = unregisteredPunchService.getUnregisteredEmployeesSummary();
        return ResponseEntity.ok(ApiResponse.success("Unregistered employees summary retrieved successfully", summary));
    }

    @PostMapping("/reconcile")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:CREATE', 'ATTENDANCE:UPDATE', 'ROLE_ADMIN', 'ROLE_SUPER_ADMIN')")
    @Operation(summary = "Reconcile all pending punches", description = "Scans all pending staged punches and auto-processes any whose employee code now exists in payroll")
    public ResponseEntity<ApiResponse<ReconcileResultResponse>> reconcileAll() {
        String currentUser = getCurrentUser();
        int reconciled = unregisteredPunchService.reconcileAllPending(currentUser);
        return ResponseEntity.ok(ApiResponse.success(
                reconciled > 0
                        ? "Successfully reconciled " + reconciled + " pending punches into attendance records"
                        : "No new matching punches found to reconcile",
                new ReconcileResultResponse(reconciled)));
    }

    @PostMapping("/reconcile/{empNo}")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:CREATE', 'ATTENDANCE:UPDATE', 'ROLE_ADMIN', 'ROLE_SUPER_ADMIN')")
    @Operation(summary = "Reconcile punches for employee", description = "Reconciles pending staged punches for a specific employee number")
    public ResponseEntity<ApiResponse<ReconcileResultResponse>> reconcileForEmployee(@PathVariable String empNo) {
        String currentUser = getCurrentUser();
        int reconciled = unregisteredPunchService.reconcilePunchesForEmployee(empNo, currentUser);
        return ResponseEntity.ok(ApiResponse.success(
                "Processed " + reconciled + " punches for employee " + empNo,
                new ReconcileResultResponse(reconciled)));
    }

    @PostMapping("/map-code")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:CREATE', 'ATTENDANCE:UPDATE')")
    @Operation(summary = "Map code to employee", description = "Maps all pending punches of a machine code to a target employee")
    public ResponseEntity<ApiResponse<ReconcileResultResponse>> mapCodeToEmployee(
            @RequestParam(required = false) String sourceCode,
            @Valid @RequestBody ManualMapPunchRequest request) {
        String effectiveSourceCode = (request.getSourceCode() != null && !request.getSourceCode().isBlank())
                ? request.getSourceCode().trim() : (sourceCode != null ? sourceCode.trim() : null);
        if (effectiveSourceCode == null || effectiveSourceCode.isBlank()) {
            throw new ValidationException("Source code is required either in request body or query parameter");
        }
        String currentUser = getCurrentUser();
        int reconciled = unregisteredPunchService.manualMapPunchesByCode(
                effectiveSourceCode, request.getTargetEmpNo(), currentUser, request.getNotes());
        return ResponseEntity.ok(ApiResponse.success(
                "Successfully mapped " + reconciled + " punches from code '" + effectiveSourceCode + "' to employee '" + request.getTargetEmpNo() + "'",
                new ReconcileResultResponse(reconciled)));
    }

    @PostMapping("/{id}/map")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:CREATE', 'ATTENDANCE:UPDATE', 'ROLE_ADMIN', 'ROLE_SUPER_ADMIN')")
    @Operation(summary = "Map single punch", description = "Maps a single staged punch to a target employee")
    public ResponseEntity<ApiResponse<Void>> mapSinglePunch(
            @PathVariable Long id,
            @Valid @RequestBody ManualMapPunchRequest request) {
        String currentUser = getCurrentUser();
        unregisteredPunchService.manualMapSinglePunch(id, request.getTargetEmpNo(), currentUser, request.getNotes());
        return ResponseEntity.ok(ApiResponse.success("Punch successfully mapped to employee " + request.getTargetEmpNo(), null));
    }

    @PostMapping("/{id}/ignore")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE:DELETE', 'ATTENDANCE:UPDATE', 'ROLE_ADMIN', 'ROLE_SUPER_ADMIN')")
    @Operation(summary = "Ignore punch", description = "Dismisses a staged punch as ignored (e.g. test punch)")
    public ResponseEntity<ApiResponse<Void>> ignorePunch(
            @PathVariable Long id,
            @RequestParam(required = false, defaultValue = "Ignored by admin") String reason) {
        String currentUser = getCurrentUser();
        unregisteredPunchService.ignorePunch(id, reason, currentUser);
        return ResponseEntity.ok(ApiResponse.success("Punch ignored successfully", null));
    }

    private String getCurrentUser() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null || auth.getName().isBlank()) {
            throw new org.springframework.security.access.AccessDeniedException("No authenticated principal found");
        }
        return auth.getName();
    }
}
