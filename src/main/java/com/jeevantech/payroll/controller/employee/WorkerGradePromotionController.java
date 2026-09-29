package com.jeevantech.payroll.controller.employee;

import com.jeevantech.payroll.dto.request.employee.WorkerPromotionActionDTO;
import com.jeevantech.payroll.dto.request.employee.WorkerPromotionRequestDTO;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.employee.WorkerPromotionAnalyticsDTO;
import com.jeevantech.payroll.dto.response.employee.WorkerPromotionResponseDTO;
import com.jeevantech.payroll.dto.response.employee.WorkerPromotionSummaryDTO;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.service.employee.WorkerGradePromotionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

import java.util.Collections;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@RestController
@RequestMapping("/api/v1/employee/worker-promotions")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Worker Grade Promotion API", description = "Endpoints for Worker Grade Promotion pipeline with 90-day analytics and multi-tier approval")
public class WorkerGradePromotionController {

    private final WorkerGradePromotionService promotionService;
    private final AuthUserRepository authUserRepository;

    private String getCurrentUserEmpNo(Authentication authentication) {
        if (authentication == null) {
            return "SYSTEM";
        }
        AuthUser user = authUserRepository.findByUsername(authentication.getName()).orElse(null);
        if (user != null && user.getEmployee() != null) {
            return user.getEmployee().getEmpNo();
        }
        return authentication.getName();
    }

    private Set<String> getUserRoles(Authentication authentication) {
        if (authentication == null) {
            return Collections.emptySet();
        }
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(Collectors.toSet());
    }

    @GetMapping("/analytics/{empNo}")
    @PreAuthorize("hasAnyAuthority('WORKER_PROMOTION:VIEW', 'WORKER_PROMOTION:CREATE', 'EMPLOYEE:VIEW_ALL', 'WORKER:VIEW_ALL', 'WORKER:APPLY')")
    @Operation(summary = "Get worker 90-day promotion analytics", description = "Fetch 90-day attendance, logged performance, merits/demerits, and intelligent worthiness fit")
    public ResponseEntity<ApiResponse<WorkerPromotionAnalyticsDTO>> getWorkerAnalytics(@PathVariable String empNo) {
        WorkerPromotionAnalyticsDTO analytics = promotionService.getWorkerAnalytics(empNo);
        return ResponseEntity.ok(ApiResponse.success("Worker analytics fetched successfully", analytics));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('WORKER_PROMOTION:CREATE', 'EMPLOYEE:CREATE', 'EMPLOYEE:UPDATE', 'WORKER:APPLY')")
    @Operation(summary = "Initiate worker grade promotion", description = "Create a worker grade promotion request with current analytics snapshot")
    public ResponseEntity<ApiResponse<WorkerPromotionResponseDTO>> createPromotionRequest(
            @Valid @RequestBody WorkerPromotionRequestDTO request,
            Authentication authentication) {
        String currentUserEmpNo = getCurrentUserEmpNo(authentication);
        WorkerPromotionResponseDTO created = promotionService.createPromotionRequest(request, currentUserEmpNo);
        return new ResponseEntity<>(
                ApiResponse.success("Worker grade promotion request submitted successfully", created),
                HttpStatus.CREATED
        );
    }

    @PostMapping("/{id}/action")
    @PreAuthorize("hasAnyAuthority('WORKER_PROMOTION:APPROVE', 'WORKER_PROMOTION:APPROVE_HOD', 'WORKER_PROMOTION:APPROVE_GM', 'WORKER_PROMOTION:APPROVE_MD')")
    @Operation(summary = "Approve or reject promotion request", description = "Review and approve/reject at current workflow level; the service rejects acting at a level whose own permission (APPROVE / APPROVE_HOD / APPROVE_GM / APPROVE_MD) the caller lacks")
    public ResponseEntity<ApiResponse<WorkerPromotionResponseDTO>> processApproval(
            @PathVariable Long id,
            @Valid @RequestBody WorkerPromotionActionDTO action,
            Authentication authentication) {
        String currentUserEmpNo = getCurrentUserEmpNo(authentication);
        Set<String> roles = getUserRoles(authentication);
        WorkerPromotionResponseDTO updated = promotionService.processApproval(id, action, currentUserEmpNo, roles);
        return ResponseEntity.ok(ApiResponse.success("Promotion request processed successfully", updated));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('WORKER_PROMOTION:VIEW', 'EMPLOYEE:VIEW_ALL', 'WORKER:VIEW_ALL', 'WORKER:APPLY')")
    @Operation(summary = "Get promotion request by ID", description = "Fetch full promotion details and multi-tier timeline")
    public ResponseEntity<ApiResponse<WorkerPromotionResponseDTO>> getPromotionById(@PathVariable Long id) {
        WorkerPromotionResponseDTO promotion = promotionService.getPromotionById(id);
        return ResponseEntity.ok(ApiResponse.success("Promotion fetched successfully", promotion));
    }

    @GetMapping("/search")
    @PreAuthorize("hasAnyAuthority('WORKER_PROMOTION:VIEW', 'EMPLOYEE:VIEW_ALL', 'WORKER:VIEW_ALL', 'WORKER:APPLY')")
    @Operation(summary = "Search worker promotions", description = "Search promotions with filter and pagination")
    public ResponseEntity<ApiResponse<PagedResponse<WorkerPromotionResponseDTO>>> searchPromotions(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer level,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdDateTime") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, size, sort);
        Page<WorkerPromotionResponseDTO> results = promotionService.searchPromotions(
                search, status, level, branchId, departmentId, divisionId, pageable);

        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(results)));
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAnyAuthority('WORKER_PROMOTION:VIEW', 'EMPLOYEE:VIEW_ALL', 'WORKER:VIEW_ALL', 'WORKER:APPLY')")
    @Operation(summary = "Get summary metrics for KPI cards", description = "Total requests, pending approvals, approved count, rejected count")
    public ResponseEntity<ApiResponse<WorkerPromotionSummaryDTO>> getSummaryCounts() {
        WorkerPromotionSummaryDTO summary = promotionService.getSummaryCounts();
        return ResponseEntity.ok(ApiResponse.success("Summary metrics fetched successfully", summary));
    }
}
