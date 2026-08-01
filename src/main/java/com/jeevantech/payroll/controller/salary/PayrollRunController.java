package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.dto.request.salary.PayrollRunRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.salary.PayrollRunEntryResponse;
import com.jeevantech.payroll.dto.response.salary.PayrollRunResponse;
import com.jeevantech.payroll.service.salary.PayrollRunService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/payroll/runs")
@RequiredArgsConstructor
public class PayrollRunController {

    private final PayrollRunService payrollRunService;

    @PostMapping
    @PreAuthorize("hasAuthority('PROCESS_PAYROLL')")
    public ResponseEntity<ApiResponse<PayrollRunResponse>> createRun(
            @Valid @RequestBody PayrollRunRequest request,
            Authentication authentication) {

        String currentUser = authentication != null ? authentication.getName() : "SYSTEM";
        
        // 1. Create the run synchronously (returns DRAFT)
        PayrollRunResponse runResponse = payrollRunService.createRun(request, currentUser);
        
        // 2. Trigger the async computation
        payrollRunService.computeRunAsync(runResponse.getId(), request.getEmpIds(), request.getPayMonth());

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(ApiResponse.<PayrollRunResponse>builder()
                .status("success")
                .message("Payroll run created and computation started in background")
                .data(runResponse)
                .build());
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('PROCESS_PAYROLL', 'HR_OVERVIEW:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<PayrollRunResponse>>> getAllRuns() {
        return ResponseEntity.ok(ApiResponse.<List<PayrollRunResponse>>builder()
                .status("success")
                .message("Fetched payroll runs")
                .data(payrollRunService.getAllRuns())
                .build());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('PROCESS_PAYROLL', 'HR_OVERVIEW:VIEW_ALL')")
    public ResponseEntity<ApiResponse<PayrollRunResponse>> getRun(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.<PayrollRunResponse>builder()
                .status("success")
                .message("Fetched payroll run details")
                .data(payrollRunService.getRun(id))
                .build());
    }

    @GetMapping("/{id}/entries")
    @PreAuthorize("hasAnyAuthority('PROCESS_PAYROLL', 'HR_OVERVIEW:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<PayrollRunEntryResponse>>> getRunEntries(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.<List<PayrollRunEntryResponse>>builder()
                .status("success")
                .message("Fetched payroll run entries")
                .data(payrollRunService.getRunEntries(id))
                .build());
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('APPROVE_PAYROLL')")
    public ResponseEntity<ApiResponse<PayrollRunResponse>> approveRun(
            @PathVariable Long id,
            Authentication authentication) {

        String currentUser = authentication != null ? authentication.getName() : "SYSTEM";
        PayrollRunResponse runResponse = payrollRunService.approveRun(id, currentUser);
        
        return ResponseEntity.ok(ApiResponse.<PayrollRunResponse>builder()
                .status("success")
                .message("Payroll run approved successfully")
                .data(runResponse)
                .build());
    }

    @PostMapping("/{id}/publish")
    @PreAuthorize("hasAuthority('PROCESS_PAYROLL')")
    public ResponseEntity<ApiResponse<PayrollRunResponse>> publishRun(
            @PathVariable Long id,
            Authentication authentication) {

        String currentUser = authentication != null ? authentication.getName() : "SYSTEM";
        PayrollRunResponse runResponse = payrollRunService.publishRun(id, currentUser);
        
        return ResponseEntity.ok(ApiResponse.<PayrollRunResponse>builder()
                .status("success")
                .message("Payroll run published and payslips generated successfully")
                .data(runResponse)
                .build());
    }

    @PostMapping("/{id}/revert")
    @PreAuthorize("hasAuthority('PROCESS_PAYROLL')")
    public ResponseEntity<ApiResponse<PayrollRunResponse>> revertRun(
            @PathVariable Long id,
            Authentication authentication) {

        String currentUser = authentication != null ? authentication.getName() : "SYSTEM";
        PayrollRunResponse runResponse = payrollRunService.revertRun(id, currentUser);
        
        return ResponseEntity.ok(ApiResponse.<PayrollRunResponse>builder()
                .status("success")
                .message("Payroll run reverted and payslips deleted successfully")
                .data(runResponse)
                .build());
    }
}
