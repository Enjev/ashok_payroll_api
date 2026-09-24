package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.salary.distribution.PaymentDistributionFilterRequest;
import com.jeevantech.payroll.dto.salary.distribution.PaymentDistributionItemDTO;
import com.jeevantech.payroll.dto.salary.distribution.PaymentDistributionSaveRequest;
import com.jeevantech.payroll.dto.salary.distribution.PaymentDistributionStatusUpdateRequest;
import com.jeevantech.payroll.service.salary.PaymentDistributionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/salary/payment-distribution")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Payment Distribution Management", description = "APIs for Payment Distribution based on Earning Type")
public class PaymentDistributionController {

    private final PaymentDistributionService paymentDistributionService;

    @GetMapping("/periods")
    @Operation(summary = "Get available earning periods for selected Earning Type")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:VIEW_ALL', 'SALARY_ASSIGNMENT:VIEW_OWN', 'PAYROLL:VIEW_ALL', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<List<String>>> getAvailablePeriods(@RequestParam(defaultValue = "SALARY") String earningType) {
        List<String> periods = paymentDistributionService.getAvailablePeriods(earningType);
        return ResponseEntity.ok(ApiResponse.success("Available periods retrieved successfully", periods));
    }

    @GetMapping("/pending")
    @Operation(summary = "Get pending candidate payment distribution list based on filters")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:VIEW_ALL', 'SALARY_ASSIGNMENT:VIEW_OWN', 'PAYROLL:VIEW_ALL', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<PagedResponse<PaymentDistributionItemDTO>>> getPendingCandidates(
            @RequestParam(required = false) String earningsType,
            @RequestParam(required = false) String earningPeriod,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer salaryCategoryId,
            @RequestParam(required = false) String searchTerm,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paidDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {

        PaymentDistributionFilterRequest filter = PaymentDistributionFilterRequest.builder()
                .earningsType(earningsType)
                .earningPeriod(earningPeriod)
                .branchId(branchId)
                .divisionId(divisionId)
                .departmentId(departmentId)
                .designationId(designationId)
                .salaryCategoryId(salaryCategoryId)
                .searchTerm(searchTerm)
                .paidDate(paidDate)
                .page(page)
                .size(size)
                .build();

        PagedResponse<PaymentDistributionItemDTO> pagedResponse = paymentDistributionService.getPendingCandidates(filter);
        return ResponseEntity.ok(ApiResponse.success("Pending distribution list retrieved successfully", pagedResponse));
    }

    @PostMapping("/save")
    @Operation(summary = "Save selected payment distribution records")
    @PreAuthorize("hasAnyAuthority('PROCESS_PAYROLL', 'SALARY_ASSIGNMENT:CREATE', 'ROLE_ADMIN', 'SALARY_ASSIGNMENT:VIEW_ALL')")
    public ResponseEntity<ApiResponse<Integer>> saveDistribution(
            @Valid @RequestBody PaymentDistributionSaveRequest request,
            Authentication authentication) {

        String currentUser = authentication != null ? authentication.getName() : "SYSTEM";
        int count = paymentDistributionService.saveDistribution(request, currentUser);
        return ResponseEntity.ok(ApiResponse.success("Successfully saved " + count + " payment distribution records", count));
    }

    @GetMapping("/history")
    @Operation(summary = "Get saved payment distribution history")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:VIEW_ALL', 'SALARY_ASSIGNMENT:VIEW_OWN', 'PAYROLL:VIEW_ALL', 'ROLE_ADMIN')")
    public ResponseEntity<ApiResponse<PagedResponse<PaymentDistributionItemDTO>>> getHistory(
            @RequestParam(required = false) String earningsType,
            @RequestParam(required = false) String earningPeriod,
            @RequestParam(required = false) String searchTerm,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate paidDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "paidDate") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("asc") ? Sort.by(sortBy).ascending() : Sort.by(sortBy).descending();
        Pageable pageable = PageRequest.of(page, size, sort);

        PaymentDistributionFilterRequest filter = PaymentDistributionFilterRequest.builder()
                .earningsType(earningsType)
                .earningPeriod(earningPeriod)
                .searchTerm(searchTerm)
                .paidDate(paidDate)
                .build();

        PagedResponse<PaymentDistributionItemDTO> history = paymentDistributionService.getHistory(filter, pageable);
        return ResponseEntity.ok(ApiResponse.success("Distribution history retrieved successfully", history));
    }

    @PutMapping("/status")
    @Operation(summary = "Update status for payment distribution records and synchronize to Bonus/EL/Payroll tables")
    @PreAuthorize("hasAnyAuthority('PROCESS_PAYROLL', 'SALARY_ASSIGNMENT:CREATE', 'ROLE_ADMIN', 'SALARY_ASSIGNMENT:VIEW_ALL')")
    public ResponseEntity<ApiResponse<Integer>> updateDistributionStatus(
            @Valid @RequestBody PaymentDistributionStatusUpdateRequest request,
            Authentication authentication) {

        String currentUser = authentication != null ? authentication.getName() : "SYSTEM";
        int count = paymentDistributionService.updateDistributionStatus(request, currentUser);
        return ResponseEntity.ok(ApiResponse.success("Successfully updated status to " + request.getTargetStatus() + " for " + count + " record(s)", count));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Update status for a single payment distribution record and synchronize to source table")
    @PreAuthorize("hasAnyAuthority('PROCESS_PAYROLL', 'SALARY_ASSIGNMENT:CREATE', 'ROLE_ADMIN', 'SALARY_ASSIGNMENT:VIEW_ALL')")
    public ResponseEntity<ApiResponse<Integer>> updateSingleDistributionStatus(
            @PathVariable Long id,
            @RequestParam String targetStatus,
            @RequestParam(required = false) String remarks,
            Authentication authentication) {

        String currentUser = authentication != null ? authentication.getName() : "SYSTEM";
        PaymentDistributionStatusUpdateRequest req = PaymentDistributionStatusUpdateRequest.builder()
                .ids(List.of(id))
                .targetStatus(targetStatus)
                .remarks(remarks)
                .build();
        int count = paymentDistributionService.updateDistributionStatus(req, currentUser);
        return ResponseEntity.ok(ApiResponse.success("Status updated to " + targetStatus, count));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete a payment distribution record and revert source table status to PENDING")
    @PreAuthorize("hasAnyAuthority('PROCESS_PAYROLL', 'SALARY_ASSIGNMENT:CREATE', 'ROLE_ADMIN', 'SALARY_ASSIGNMENT:VIEW_ALL')")
    public ResponseEntity<ApiResponse<Boolean>> deleteDistribution(
            @PathVariable Long id,
            Authentication authentication) {

        String currentUser = authentication != null ? authentication.getName() : "SYSTEM";
        boolean deleted = paymentDistributionService.deleteDistribution(id, currentUser);
        return ResponseEntity.ok(ApiResponse.success("Payment distribution record deleted successfully and reverted to PENDING", deleted));
    }

    @DeleteMapping("/bulk")
    @Operation(summary = "Delete multiple payment distribution records and revert source table status to PENDING")
    @PreAuthorize("hasAnyAuthority('PROCESS_PAYROLL', 'SALARY_ASSIGNMENT:CREATE', 'ROLE_ADMIN', 'SALARY_ASSIGNMENT:VIEW_ALL')")
    public ResponseEntity<ApiResponse<Integer>> deleteBulkDistribution(
            @RequestBody List<Long> ids,
            Authentication authentication) {

        String currentUser = authentication != null ? authentication.getName() : "SYSTEM";
        int count = paymentDistributionService.deleteBulkDistribution(ids, currentUser);
        return ResponseEntity.ok(ApiResponse.success("Successfully deleted " + count + " payment distribution record(s) and reverted to PENDING", count));
    }

}
