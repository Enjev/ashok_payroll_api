package com.jeevantech.payroll.controller.employee;

import com.jeevantech.payroll.dto.employee.PerformanceLogDTO;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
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

@Slf4j
@RestController
@RequestMapping("/api/v1/performance-logs")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Employee Performance Log", description = "Endpoints for managers to log performance merits/demerits")
public class PerformanceLogController {

    private final PerformanceLogService performanceLogService;
    private final AuthUserRepository authUserRepository;

    private String getManagerEmpNo(Principal principal) {
        AuthUser user = authUserRepository.findByUsername(principal.getName())
                .orElseThrow(() -> new ResourceNotFoundException("AuthUser", "username", principal.getName()));
        if (user.getEmployee() != null) {
            return user.getEmployee().getEmpNo();
        }
        return principal.getName();
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:CREATE', 'EMPLOYEE:UPDATE')")
    @Operation(summary = "Create a performance log", description = "Create a new merit or demerit log for a subordinate")
    public ResponseEntity<ApiResponse<PerformanceLogDTO>> createLog(
            @Valid @RequestBody PerformanceLogDTO dto, 
            Principal principal) {
        String managerEmpNo = getManagerEmpNo(principal);
        PerformanceLogDTO created = performanceLogService.createLog(dto, managerEmpNo);
        return ResponseEntity.ok(ApiResponse.success(created));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:VIEW_ALL', 'EMPLOYEE:VIEW_OWN')")
    @Operation(summary = "Get performance logs", description = "Get performance logs created by the current manager or all logs if admin")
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
        
        boolean isViewAll = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("EMPLOYEE:VIEW_ALL") || a.getAuthority().equals("ROLE_ADMIN"));
                
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdDateTime"));
        Page<PerformanceLogDTO> logs;
        
        if (isViewAll) {
            logs = performanceLogService.getAllLogs(search, startDate, endDate, branchId, divisionId, departmentId, designationId, categoryId, pageable);
        } else {
            String managerEmpNo = getManagerEmpNo(authentication);
            logs = performanceLogService.getLogsForManager(managerEmpNo, search, startDate, endDate, branchId, divisionId, departmentId, designationId, categoryId, pageable);
        }
        
        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(logs)));
    }

    @GetMapping("/employee/{empNo}")
    @PreAuthorize("hasAuthority('EMPLOYEE:VIEW_ALL')")
    @Operation(summary = "Get performance logs for a specific employee")
    public ResponseEntity<ApiResponse<PagedResponse<PerformanceLogDTO>>> getLogsByEmployee(
            @PathVariable String empNo,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "logDate", "createdDateTime"));
        Page<PerformanceLogDTO> logs = performanceLogService.getLogsByEmployee(empNo, pageable);
        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(logs)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Update a performance log")
    public ResponseEntity<ApiResponse<PerformanceLogDTO>> updateLog(
            @PathVariable Long id,
            @Valid @RequestBody PerformanceLogDTO dto, 
            Authentication authentication) {
        // TODO: [C-3] Refactor privilege escalation: EMPLOYEE:VIEW_ALL is a read permission and should not act as admin override.
        // Introduce a dedicated authority (e.g. PERFORMANCE_LOG:ADMIN or ROLE_SUPER_ADMIN) later.
        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("EMPLOYEE:VIEW_ALL") || a.getAuthority().equals("ROLE_ADMIN"));
        String managerEmpNo = getManagerEmpNo(authentication);
        PerformanceLogDTO updated = performanceLogService.updateLog(id, dto, managerEmpNo, isAdmin);
        return ResponseEntity.ok(ApiResponse.success(updated));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:DELETE')")
    @Operation(summary = "Delete a performance log")
    public ResponseEntity<ApiResponse<Void>> deleteLog(
            @PathVariable Long id, 
            Authentication authentication) {
        // TODO: [C-3] Refactor privilege escalation: EMPLOYEE:VIEW_ALL is a read permission and should not act as admin override.
        // Introduce a dedicated authority (e.g. PERFORMANCE_LOG:ADMIN or ROLE_SUPER_ADMIN) later.
        boolean isAdmin = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("EMPLOYEE:VIEW_ALL") || a.getAuthority().equals("ROLE_ADMIN"));
        String managerEmpNo = getManagerEmpNo(authentication);
        performanceLogService.deleteLog(id, managerEmpNo, isAdmin);
        return ResponseEntity.ok(ApiResponse.success(null));
    }
}
