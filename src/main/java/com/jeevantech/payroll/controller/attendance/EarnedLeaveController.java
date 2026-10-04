package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.leave.EarnedLeaveFilterRequest;
import com.jeevantech.payroll.dto.request.leave.EarnedLeavePayoutRequest;
import java.util.List;
import com.jeevantech.payroll.dto.request.leave.UpdateEarnedLeaveRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.leave.EarnedLeaveHistoryResponse;
import com.jeevantech.payroll.dto.response.leave.EarnedLeaveSummaryResponse;
import com.jeevantech.payroll.service.attendance.EarnedLeaveService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/leave/earned-leave")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Earned Leave Management", description = "APIs for Earned Leave (EL) calculation, tracking, and history")
public class EarnedLeaveController {

    private final EarnedLeaveService earnedLeaveService;

    @GetMapping
    @Operation(summary = "Get Paged Earned Leave list with filters")
    @PreAuthorize("hasAnyAuthority('EARNED_LEAVE:VIEW_ALL', 'LEAVE:VIEW_ALL', 'LEAVE:VIEW_OWN')")
    public ResponseEntity<ApiResponse<PagedResponse<EarnedLeaveSummaryResponse>>> getEarnedLeaves(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) String searchTerm,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) Integer salaryCategoryId,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) Integer accommodationId,
            @RequestParam(required = false) String eligibilityStatus,
            @RequestParam(defaultValue = "0") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {

        Integer effectiveCatId = categoryId != null ? categoryId : salaryCategoryId;

        EarnedLeaveFilterRequest request = EarnedLeaveFilterRequest.builder()
                .year(year)
                .searchTerm(searchTerm)
                .branchId(branchId)
                .divisionId(divisionId)
                .departmentId(departmentId)
                .designationId(designationId)
                .categoryId(effectiveCatId)
                .salaryCategoryId(effectiveCatId)
                .gender(gender)
                .accommodationId(accommodationId)
                .eligibilityStatus(eligibilityStatus)
                .page(page)
                .size(PaginationConfig.capSize(size))
                .build();

        PagedResponse<EarnedLeaveSummaryResponse> response = earnedLeaveService.getPagedEarnedLeaves(request);
        return ResponseEntity.ok(ApiResponse.success("Earned Leave records fetched successfully", response));
    }

    @PostMapping("/sync")
    @Operation(summary = "Batch calculate or sync Earned Leave for a given year")
    @PreAuthorize("hasAuthority('EARNED_LEAVE:UPDATE')")
    public ResponseEntity<ApiResponse<String>> syncEarnedLeave(
            @RequestParam(required = false) Integer year) {
        if (year == null) {
            year = java.time.LocalDate.now().getYear();
        }
        int count = earnedLeaveService.syncOrCalculateEarnedLeaves(year);
        return ResponseEntity.ok(ApiResponse.success(
                String.format("Successfully calculated and synchronized Earned Leave for year %d (%d employees processed)", year, count),
                "SUCCESS"));
    }

    @GetMapping("/history")
    @Operation(summary = "Get Employee Month-wise Earned Leave History")
    @PreAuthorize("hasAnyAuthority('EARNED_LEAVE:VIEW_ALL', 'LEAVE:VIEW_ALL', 'LEAVE:VIEW_OWN')")
    public ResponseEntity<ApiResponse<EarnedLeaveHistoryResponse>> getEarnedLeaveHistory(
            @Parameter(description = "Employee number", required = true)
            @RequestParam String empNo,
            @Parameter(description = "Year", required = false)
            @RequestParam(required = false) Integer year) {
        if (year == null) {
            year = java.time.LocalDate.now().getYear();
        }
        EarnedLeaveHistoryResponse history = earnedLeaveService.getEarnedLeaveHistory(empNo, year);
        return ResponseEntity.ok(ApiResponse.success("Employee Earned Leave history fetched successfully", history));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update Earned Leave record manually")
    @PreAuthorize("hasAuthority('EARNED_LEAVE:UPDATE')")
    public ResponseEntity<ApiResponse<EarnedLeaveSummaryResponse>> updateEarnedLeave(
            @PathVariable Long id,
            @RequestBody UpdateEarnedLeaveRequest request) {
        EarnedLeaveSummaryResponse updated = earnedLeaveService.updateEarnedLeave(id, request);
        return ResponseEntity.ok(ApiResponse.success("Earned Leave record updated successfully", updated));
    }
    @PostMapping("/calculate")
    @Operation(summary = "Calculate and save EL payout amount for selected employees")
    @PreAuthorize("hasAuthority('EARNED_LEAVE:UPDATE')")
    public ResponseEntity<ApiResponse<List<EarnedLeaveSummaryResponse>>> calculatePayout(
            @Valid @RequestBody EarnedLeavePayoutRequest request) {
        List<EarnedLeaveSummaryResponse> results = earnedLeaveService.calculatePayout(request);
        return ResponseEntity.ok(ApiResponse.success(
                String.format("Successfully calculated EL payout for %d employee(s)", results.size()),
                results));
    }

    @PostMapping("/reset")
    @Operation(summary = "Reset EL payout calculation and status for selected employees")
    @PreAuthorize("hasAuthority('EARNED_LEAVE:UPDATE')")
    public ResponseEntity<ApiResponse<Integer>> resetPayout(
            @Valid @RequestBody EarnedLeavePayoutRequest request) {
        int count = earnedLeaveService.resetPayout(request);
        return ResponseEntity.ok(ApiResponse.success(
                String.format("Successfully reset EL payout calculation for %d employee(s)", count),
                count));
    }
}