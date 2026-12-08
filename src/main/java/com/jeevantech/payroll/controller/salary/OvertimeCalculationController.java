package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.salary.overtime.*;
import com.jeevantech.payroll.service.salary.OvertimeCalculationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/v1/overtime/calculation")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Overtime Payment Calculation", description = "APIs for Employee Overtime calculation, tracking, and payout")
public class OvertimeCalculationController {

    private final OvertimeCalculationService overtimeCalculationService;

    @GetMapping
    @Operation(summary = "Get Paged Employee Overtime Calculation List")
    @PreAuthorize("hasAnyAuthority('OVERTIME_PAYMENT:VIEW_ALL', 'OVERTIME:VIEW_ALL', 'SALARY_ASSIGNMENT:VIEW_ALL')")
    public ResponseEntity<ApiResponse<PagedResponse<OvertimeCalculationResponse>>> getOvertimeList(
            @RequestParam(required = false) Integer companyId,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer salaryCategoryId,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) Integer accommodationId,
            @RequestParam(required = false) String searchTerm,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) BigDecimal minOvertimeHours,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("asc") ? Sort.by(sortBy).ascending() : Sort.by(sortBy).descending();
        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);

        PagedResponse<OvertimeCalculationResponse> result = overtimeCalculationService.getOvertimeList(
                companyId, year, month, branchId, divisionId, departmentId, designationId,
                salaryCategoryId, gender, accommodationId, searchTerm, status, minOvertimeHours, pageable);

        return ResponseEntity.ok(ApiResponse.success("Overtime calculation list retrieved successfully", result));
    }

    @GetMapping("/{id}/daywise")
    @Operation(summary = "Get Employee Day-Wise Overtime Breakdown for Month")
    @PreAuthorize("hasAnyAuthority('OVERTIME_PAYMENT:VIEW_ALL', 'OVERTIME:VIEW_ALL', 'SALARY_ASSIGNMENT:VIEW_ALL')")
    public ResponseEntity<ApiResponse<OvertimeDaywiseDetailResponse>> getDaywiseOvertimeDetails(@PathVariable Long id) {
        OvertimeDaywiseDetailResponse response = overtimeCalculationService.getDaywiseOvertimeDetails(id);
        return ResponseEntity.ok(ApiResponse.success("Daywise overtime breakdown retrieved successfully", response));
    }

    @PostMapping("/sync")
    @Operation(summary = "Calculate / Sync Overtime records from attendance and overtime requests")
    @PreAuthorize("hasAnyAuthority('OVERTIME_PAYMENT:CREATE', 'OVERTIME:APPROVE', 'PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<Integer>> syncOvertime(@Valid @RequestBody OvertimeCalculationRequest request) {
        overtimeCalculationService.restoreRemoved(
                request.getCompanyId(), request.getCalculationYear(), request.getCalculationMonth());
        int count = overtimeCalculationService.calculateOrSyncOvertime(request);
        return ResponseEntity.ok(ApiResponse.success("Overtime calculation synced for " + count + " employee(s)", count));
    }

    @PostMapping("/calculate")
    @Operation(summary = "Calculate Overtime payment for selected employees")
    @PreAuthorize("hasAnyAuthority('OVERTIME_PAYMENT:CREATE', 'OVERTIME:APPROVE', 'PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<List<OvertimeCalculationResponse>>> calculatePayout(
            @Valid @RequestBody OvertimePayoutRequest request) {
        List<OvertimeCalculationResponse> updated = overtimeCalculationService.calculateSelectedPayout(request);
        return ResponseEntity.ok(ApiResponse.success("Overtime calculated for " + updated.size() + " employee(s)", updated));
    }

    @PostMapping("/save")
    @Operation(summary = "Save Overtime payment for selected employees")
    @PreAuthorize("hasAnyAuthority('OVERTIME_PAYMENT:CREATE', 'OVERTIME:APPROVE', 'PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<List<OvertimeCalculationResponse>>> saveCalculatedOvertime(
            @Valid @RequestBody OvertimeSaveRequest request) {
        List<OvertimeCalculationResponse> updated = overtimeCalculationService.saveCalculatedOvertime(request);
        return ResponseEntity.ok(ApiResponse.success("Overtime payment saved for " + updated.size() + " employee(s)", updated));
    }

    @PostMapping("/reset")
    @Operation(summary = "Reset Overtime payment calculation for selected employees")
    @PreAuthorize("hasAnyAuthority('OVERTIME_PAYMENT:CREATE', 'OVERTIME:APPROVE', 'PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<List<OvertimeCalculationResponse>>> resetPayout(
            @Valid @RequestBody OvertimePayoutRequest request) {
        List<OvertimeCalculationResponse> updated = overtimeCalculationService.resetPayout(request);
        return ResponseEntity.ok(ApiResponse.success("Reset overtime calculation for " + updated.size() + " employee(s)", updated));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete single Overtime Calculation record")
    @PreAuthorize("hasAnyAuthority('OVERTIME_PAYMENT:CREATE', 'OVERTIME:APPROVE', 'PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<Void>> deleteOvertimeCalculation(@PathVariable Long id) {
        overtimeCalculationService.deleteOvertimeCalculation(id);
        return ResponseEntity.ok(ApiResponse.success("Overtime calculation record deleted successfully", null));
    }

    @PostMapping("/delete-batch")
    @Operation(summary = "Delete multiple Overtime Calculation records")
    @PreAuthorize("hasAnyAuthority('OVERTIME_PAYMENT:CREATE', 'OVERTIME:APPROVE', 'PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<Integer>> deleteOvertimeCalculationsBatch(
            @RequestBody OvertimeDeleteRequest request) {
        int deleted = overtimeCalculationService.deleteOvertimeCalculationsBatch(request);
        return ResponseEntity.ok(ApiResponse.success("Deleted " + deleted + " overtime calculation record(s)", deleted));
    }
}