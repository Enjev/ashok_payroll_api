package com.jeevantech.payroll.controller.employee;

import com.jeevantech.payroll.dto.employee.PerformanceLogDTO;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.service.employee.EmployeeScopeResolver;
import com.jeevantech.payroll.service.employee.PerformanceLogService;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.time.LocalDate;
import java.util.Set;

@Slf4j
@RestController
@RequestMapping("/api/v1/performance-logs")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Employee Performance Log", description = "Endpoints for managers to log performance merits/demerits")
public class PerformanceLogController {

    private final PerformanceLogService performanceLogService;
    private final AuthUserRepository authUserRepository;
    private final EmployeeScopeResolver employeeScopeResolver;

    /**
     * Employee-directory view authorities that carry a visibility scope
     * (the same set the Employee listing page is scoped by).
     */
    private static final Set<String> EMPLOYEE_VIEW_AUTHORITIES = Set.of(
            "EMPLOYEE:VIEW_ALL", "EMPLOYEE:VIEW_BRANCHWISE", "EMPLOYEE:VIEW_DIVISIONWISE",
            "EMPLOYEE:VIEW_DEPARTMENTWISE", "EMPLOYEE:VIEW_OWN", "WORKER:VIEW_ALL");

    private boolean hasEmployeeViewAuthority(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(a -> EMPLOYEE_VIEW_AUTHORITIES.contains(a.getAuthority()));
    }

    /**
     * Enforce Employee-listing-style visibility on a target employee: callers with an
     * employee-directory view grant must stay inside their resolved scope; callers
     * without one (e.g. worker self-service) may only act on their own record.
     */
    private void assertEmployeeInViewScope(Authentication authentication, String empNo) {
        boolean inScope;
        if (hasEmployeeViewAuthority(authentication)) {
            inScope = employeeScopeResolver.canView(empNo);
        } else {
            inScope = empNo != null && empNo.equals(getManagerEmpNo(authentication));
        }
        if (!inScope) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "Employee " + empNo + " is outside your visibility scope");
        }
    }

    /**
     * Whether the caller may act on a performance log they did not author.
     *
     * <p>Deliberately does NOT accept {@code EMPLOYEE:VIEW_ALL}. That is a read grant held by
     * every HR viewer and by the Employee List, Helper List and Settlement screens — treating it
     * as an admin override let anyone who could see the employee directory edit or delete
     * another manager's disciplinary record, defeating the ownership check in the service.</p>
     */
    private boolean canAdministerLogs(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .anyMatch(a -> "PERFORMANCE_LOG:ADMIN".equals(a.getAuthority())
                            || "ROLE_SUPER_ADMIN".equals(a.getAuthority()));
    }

    private String getManagerEmpNo(Principal principal) {
        AuthUser user = authUserRepository.findByUsername(principal.getName())
                .orElseThrow(() -> new ResourceNotFoundException("AuthUser", "username", principal.getName()));
        if (user.getEmployee() != null) {
            return user.getEmployee().getEmpNo();
        }
        return principal.getName();
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:CREATE', 'EMPLOYEE:UPDATE', 'WORKER:APPLY')")
    @Operation(summary = "Create a performance log", description = "Create a new merit or demerit log for an employee inside the caller's visibility scope")
    public ResponseEntity<ApiResponse<PerformanceLogDTO>> createLog(
            @Valid @RequestBody PerformanceLogDTO dto, 
            Principal principal,
            Authentication authentication) {
        assertEmployeeInViewScope(authentication, dto.getEmpNo());
        String managerEmpNo = getManagerEmpNo(principal);
        PerformanceLogDTO created = performanceLogService.createLog(dto, managerEmpNo);
        return ResponseEntity.ok(ApiResponse.success(created));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:VIEW_ALL', 'EMPLOYEE:VIEW_BRANCHWISE', 'EMPLOYEE:VIEW_DIVISIONWISE', 'EMPLOYEE:VIEW_DEPARTMENTWISE', 'EMPLOYEE:VIEW_OWN', 'WORKER:VIEW_ALL', 'WORKER:APPLY')")
    @Operation(summary = "Get performance logs", description = "Logs are restricted to employees inside the caller's EMPLOYEE:VIEW_* scope, exactly like the Employee listing page")
    public ResponseEntity<ApiResponse<PagedResponse<PerformanceLogDTO>>> getLogs(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            Authentication authentication) {

        // Employee visibility scoping, same hierarchy as the Employee listing:
        // VIEW_ALL > BRANCH > DIVISION > DEPARTMENT > OWN. Callers with no employee
        // directory view grant (worker self-service) see only their own record's logs.
        String empNoFilter = null;
        if (hasEmployeeViewAuthority(authentication)) {
            EmployeeScopeResolver.EmployeeScope scope = employeeScopeResolver.resolve();
            switch (scope.level()) {
                case OWN -> empNoFilter = scope.ownEmpNo();
                case BRANCH -> branchId = scope.branchId();
                case DIVISION -> divisionId = scope.divisionId();
                case DEPARTMENT -> departmentId = scope.departmentId();
                default -> { /* ALL: no extra filter */ }
            }
        } else {
            empNoFilter = getManagerEmpNo(authentication);
        }

        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdDateTime"));
        Page<PerformanceLogDTO> logs = performanceLogService.getAllLogs(
                search, startDate, endDate, branchId, divisionId, departmentId, designationId, categoryId, empNoFilter, pageable);

        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(logs)));
    }

    @GetMapping("/employee/{empNo}")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:VIEW_ALL', 'EMPLOYEE:VIEW_BRANCHWISE', 'EMPLOYEE:VIEW_DIVISIONWISE', 'EMPLOYEE:VIEW_DEPARTMENTWISE', 'EMPLOYEE:VIEW_OWN', 'WORKER:VIEW_ALL') and @employeeScopeResolver.canView(#empNo)")
    @Operation(summary = "Get performance logs for a specific employee", description = "Only callable for employees inside the caller's visibility scope")
    public ResponseEntity<ApiResponse<PagedResponse<PerformanceLogDTO>>> getLogsByEmployee(
            @PathVariable String empNo,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "logDate", "createdDateTime"));
        Page<PerformanceLogDTO> logs = performanceLogService.getLogsByEmployee(empNo, pageable);
        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(logs)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:UPDATE', 'WORKER:APPLY')")
    @Operation(summary = "Update a performance log")
    public ResponseEntity<ApiResponse<PerformanceLogDTO>> updateLog(
            @PathVariable Long id,
            @Valid @RequestBody PerformanceLogDTO dto, 
            Authentication authentication) {
        boolean isAdmin = canAdministerLogs(authentication);
        String managerEmpNo = getManagerEmpNo(authentication);
        PerformanceLogDTO updated = performanceLogService.updateLog(id, dto, managerEmpNo, isAdmin);
        return ResponseEntity.ok(ApiResponse.success(updated));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:DELETE', 'WORKER:APPLY')")
    @Operation(summary = "Delete a performance log")
    public ResponseEntity<ApiResponse<Void>> deleteLog(
            @PathVariable Long id, 
            Authentication authentication) {
        boolean isAdmin = canAdministerLogs(authentication);
        String managerEmpNo = getManagerEmpNo(authentication);
        performanceLogService.deleteLog(id, managerEmpNo, isAdmin);
        return ResponseEntity.ok(ApiResponse.success(null));
    }
}
