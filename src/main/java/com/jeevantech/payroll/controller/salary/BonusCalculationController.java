package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.salary.bonus.*;
import com.jeevantech.payroll.service.salary.BonusCalculationService;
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

import java.util.List;

@RestController
@RequestMapping("/api/v1/salary/bonus")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Salary Bonus Management", description = "APIs for Employee Bonus calculation, tracking, and payout")
public class BonusCalculationController {

    private final BonusCalculationService bonusCalculationService;

    @GetMapping
    @Operation(summary = "Get Paged Employee Bonus List")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:VIEW_ALL', 'SALARY_ASSIGNMENT:VIEW_OWN', 'PAYROLL:VIEW_ALL', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<PagedResponse<BonusCalculationResponse>>> getBonusList(
            @RequestParam(required = false) Integer companyId,
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer salaryCategoryId,
            @RequestParam(required = false) String searchTerm,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("asc") ? Sort.by(sortBy).ascending() : Sort.by(sortBy).descending();
        Pageable pageable = PageRequest.of(page, size, sort);

        PagedResponse<BonusCalculationResponse> result = bonusCalculationService.getBonusList(
                companyId, year, branchId, divisionId, departmentId, designationId, salaryCategoryId, searchTerm, status, pageable);

        return ResponseEntity.ok(ApiResponse.success("Bonus list retrieved successfully", result));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get Employee Bonus Details including 12 months breakdown")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:VIEW_ALL', 'SALARY_ASSIGNMENT:VIEW_OWN', 'PAYROLL:VIEW_ALL', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<BonusCalculationDetailResponse>> getBonusDetail(@PathVariable Long id) {
        BonusCalculationDetailResponse detail = bonusCalculationService.getBonusDetail(id);
        return ResponseEntity.ok(ApiResponse.success("Bonus details retrieved successfully", detail));
    }

    @PostMapping("/calculate")
    @Operation(summary = "Calculate / Sync Bonus based on Bonus Master")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:CREATE', 'PROCESS_PAYROLL', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<Integer>> calculateBonus(@Valid @RequestBody BonusCalculationRequest request) {
        int count = bonusCalculationService.calculateOrSyncBonus(request);
        return ResponseEntity.ok(ApiResponse.success("Bonus calculation completed for " + count + " employee(s)", count));
    }

    @PutMapping("/{id}/opening-salary")
    @Operation(summary = "Update Opening Earning Salary and Recalculate")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:CREATE', 'PROCESS_PAYROLL', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<BonusCalculationDetailResponse>> updateOpeningSalary(
            @PathVariable Long id,
            @Valid @RequestBody UpdateOpeningSalaryRequest request) {
        BonusCalculationDetailResponse updated = bonusCalculationService.updateOpeningSalary(id, request);
        return ResponseEntity.ok(ApiResponse.success("Opening salary updated and bonus recalculated successfully", updated));
    }

    @PutMapping("/{id}/status")
    @Operation(summary = "Update Bonus Status")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:CREATE', 'PROCESS_PAYROLL', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<BonusCalculationResponse>> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateBonusStatusRequest request) {
        BonusCalculationResponse updated = bonusCalculationService.updateStatus(id, request);
        return ResponseEntity.ok(ApiResponse.success("Bonus status updated successfully", updated));
    }

    @PostMapping("/payout")
    @Operation(summary = "Calculate / Mark Payout for selected employees")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:CREATE', 'PROCESS_PAYROLL', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<List<BonusCalculationResponse>>> calculatePayout(
            @Valid @RequestBody BonusPayoutRequest request) {
        List<BonusCalculationResponse> result = bonusCalculationService.calculatePayout(request);
        return ResponseEntity.ok(ApiResponse.success("Bonus payout processed for " + result.size() + " employee(s)", result));
    }

    @PostMapping("/reset")
    @Operation(summary = "Reset Payout for selected employees")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:CREATE', 'PROCESS_PAYROLL', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<List<BonusCalculationResponse>>> resetPayout(
            @Valid @RequestBody BonusPayoutRequest request) {
        List<BonusCalculationResponse> result = bonusCalculationService.resetPayout(request);
        return ResponseEntity.ok(ApiResponse.success("Bonus payout reset for " + result.size() + " employee(s)", result));
    }

    @GetMapping("/config")
    @Operation(summary = "Get Company-Based Year and Month Configuration")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:VIEW_ALL', 'SALARY_ASSIGNMENT:VIEW_OWN', 'PAYROLL:VIEW_ALL', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<CompanyBonusConfigResponse>> getCompanyBonusConfig(
            @RequestParam Integer companyId,
            @RequestParam(required = false) Integer year) {
        CompanyBonusConfigResponse config = bonusCalculationService.getCompanyBonusConfig(companyId, year);
        return ResponseEntity.ok(ApiResponse.success("Company bonus configuration retrieved successfully", config));
    }
}