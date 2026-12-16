package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.dto.request.salary.PayrollRunActionRequest;
import com.jeevantech.payroll.dto.request.salary.PayrollRunRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.salary.PayrollRunEntryResponse;
import com.jeevantech.payroll.dto.response.salary.PayrollRunResponse;
import com.jeevantech.payroll.entity.salary.PayrollRunAudit;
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
    private final com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard prerequisiteGuard;

    @PostMapping
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<PayrollRunResponse>> createRun(
            @Valid @RequestBody PayrollRunRequest request,
            Authentication authentication) {

        String currentUser = authentication != null ? authentication.getName() : "SYSTEM";

        // The Payroll Process page owns employees that sit in one of its batches: running them from here
        // would cut across the batch (membership frozen, steps skipped). Anyone else can still be run here.
        java.util.Set<String> inBatch = prerequisiteGuard.inLiveBatch(request.getPayMonth(), request.getEmpIds());
        if (!inBatch.isEmpty()) {
            throw new com.jeevantech.payroll.exception.ValidationException(inBatch.size()
                    + " selected employee(s) are in a Payroll Process batch for " + request.getPayMonth()
                    + " (" + String.join(", ", inBatch.stream().limit(8).toList()) + (inBatch.size() > 8 ? ", ..." : "")
                    + "). Run them from the Payroll Process page, or remove them from the batch first.");
        }

        // Attendance must be finalized for everyone in the run. Without this the run was created and the
        // employee skipped, leaving a zero entry that still locked their attendance.
        prerequisiteGuard.assertAttendanceFinalized(request.getPayMonth(), request.getEmpIds(), "a payroll run");

        prerequisiteGuard.assertNoPendingSalaryRevision(request.getPayMonth(), request.getEmpIds());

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
    @PreAuthorize("hasAnyAuthority('PAYROLL_RUN:VIEW_ALL', 'HR_OVERVIEW:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<PayrollRunResponse>>> getAllRuns() {
        return ResponseEntity.ok(ApiResponse.<List<PayrollRunResponse>>builder()
                .status("success")
                .message("Fetched payroll runs")
                .data(payrollRunService.getAllRuns())
                .build());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('PAYROLL_RUN:VIEW_ALL', 'HR_OVERVIEW:VIEW_ALL')")
    public ResponseEntity<ApiResponse<PayrollRunResponse>> getRun(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.<PayrollRunResponse>builder()
                .status("success")
                .message("Fetched payroll run details")
                .data(payrollRunService.getRun(id))
                .build());
    }

    @GetMapping("/{id}/entries")
    @PreAuthorize("hasAnyAuthority('PAYROLL_RUN:VIEW_ALL', 'HR_OVERVIEW:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<PayrollRunEntryResponse>>> getRunEntries(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.<List<PayrollRunEntryResponse>>builder()
                .status("success")
                .message("Fetched payroll run entries")
                .data(payrollRunService.getRunEntries(id))
                .build());
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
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
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<PayrollRunResponse>> publishRun(
            @PathVariable Long id,
            Authentication authentication) {

        String currentUser = authentication != null ? authentication.getName() : "SYSTEM";
        PayrollRunResponse runResponse = payrollRunService.startPublish(id);
        payrollRunService.publishRunAsync(id, currentUser);

        return ResponseEntity.status(HttpStatus.ACCEPTED).body(ApiResponse.<PayrollRunResponse>builder()
                .status("success")
                .message("Publishing started in background")
                .data(runResponse)
                .build());
    }

    /**
     * Recall a published run.
     *
     * <p>Payslips are <b>deactivated, not deleted</b>, so the figures employees were actually paid
     * stay inspectable and the month can be rerun as a new attempt. A reason is mandatory.</p>
     */
    @PostMapping("/{id}/revert")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<PayrollRunResponse>> revertRun(
            @PathVariable Long id,
            @Valid @RequestBody PayrollRunActionRequest request,
            Authentication authentication) {

        String currentUser = authentication != null ? authentication.getName() : "SYSTEM";
        PayrollRunResponse runResponse = payrollRunService.revertRun(
                id, currentUser, request.getReason(), request.isOverrideWindow());

        return ResponseEntity.ok(ApiResponse.<PayrollRunResponse>builder()
                .status("success")
                .message("Payroll run recalled. Payslips were deactivated and retained for audit — "
                       + "the month can now be rerun as a new attempt.")
                .data(runResponse)
                .build());
    }

    /**
     * Abandon a DRAFT or COMPUTED run, freeing the month for a new attempt.
     *
     * <p>Entries are deactivated rather than deleted. Previously there was no way to discard a bad
     * COMPUTED run at all: it was stuck, and it blocked its own replacement.</p>
     */
    @PostMapping("/{id}/discard")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<PayrollRunResponse>> discardRun(
            @PathVariable Long id,
            @Valid @RequestBody PayrollRunActionRequest request,
            Authentication authentication) {

        String currentUser = authentication != null ? authentication.getName() : "SYSTEM";
        PayrollRunResponse runResponse = payrollRunService.discardRun(id, currentUser, request.getReason());

        return ResponseEntity.ok(ApiResponse.<PayrollRunResponse>builder()
                .status("success")
                .message("Payroll run discarded. The month is free for a new attempt.")
                .data(runResponse)
                .build());
    }

    /** Withdraw approval, returning an APPROVED run to COMPUTED so it can be corrected. */
    @PostMapping("/{id}/unapprove")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<PayrollRunResponse>> unapproveRun(
            @PathVariable Long id,
            @Valid @RequestBody PayrollRunActionRequest request,
            Authentication authentication) {

        String currentUser = authentication != null ? authentication.getName() : "SYSTEM";
        PayrollRunResponse runResponse = payrollRunService.unapproveRun(id, currentUser, request.getReason());

        return ResponseEntity.ok(ApiResponse.<PayrollRunResponse>builder()
                .status("success")
                .message("Approval withdrawn. The run is back to COMPUTED.")
                .data(runResponse)
                .build());
    }

    /**
     * The audit trail for one run — every transition with its actor, timestamp, reason and totals.
     *
     * <p>Replaces reading run detail out of the free-text {@code remarks} column.</p>
     */
    @GetMapping("/{id}/audit")
    @PreAuthorize("hasAnyAuthority('PAYROLL_RUN:VIEW_ALL', 'HR_OVERVIEW:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<PayrollRunAudit>>> getRunAudit(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.<List<PayrollRunAudit>>builder()
                .status("success")
                .message("Fetched payroll run audit trail")
                .data(payrollRunService.getRunAudit(id))
                .build());
    }

    /**
     * Every attempt for a month, newest first — the run history.
     *
     * <p>A month may be run many times; only one attempt is active. This is what lets the UI show
     * "attempt 3 of 3, previous attempts recalled by X on date Y".</p>
     */
    @GetMapping("/attempts")
    @PreAuthorize("hasAnyAuthority('PAYROLL_RUN:VIEW_ALL', 'HR_OVERVIEW:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<PayrollRunResponse>>> getAttempts(
            @RequestParam String payMonth,
            @RequestParam(defaultValue = "FULL_RUN") String runType) {
        return ResponseEntity.ok(ApiResponse.<List<PayrollRunResponse>>builder()
                .status("success")
                .message("Fetched payroll run attempts for " + payMonth)
                .data(payrollRunService.getAttempts(payMonth, runType))
                .build());
    }
}
