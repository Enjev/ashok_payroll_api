package com.jeevantech.payroll.controller.process;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.salary.PayrollRunResponse;
import com.jeevantech.payroll.service.process.BatchStore;
import com.jeevantech.payroll.service.process.PayrollProcessPolicy;
import com.jeevantech.payroll.service.process.PayrollProcessService;
import com.jeevantech.payroll.service.process.ProcessViews.*;
import com.jeevantech.payroll.service.process.readiness.ReadinessService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * The guided monthly payroll process: pick a scope (a batch), then take it through the steps in
 * order. Order and prerequisites are enforced by {@link PayrollProcessService}, not by this layer.
 *
 * <p>Reads need {@code PAYROLL_RUN:VIEW_ALL}; every action needs {@code PAYROLL_RUN:CREATE}, except
 * finalizing attendance, which keeps its own {@code MONTHLY_SUMMARY:UPDATE}.</p>
 */
@RestController
@RequestMapping("/api/v1/payroll/process")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Payroll Process", description = "Guided step-by-step monthly payroll, by batch")
public class PayrollProcessController {

    private final PayrollProcessService process;
    private final PayrollProcessPolicy policy;
    private final com.jeevantech.payroll.service.process.StepReviewService stepReview;
    private final com.jeevantech.payroll.service.process.StepEditService stepEdit;

    public record CreateBatchRequest(String payMonth, String name, String scopeDesc,
                                     List<Integer> branchIds, List<Integer> divisionIds,
                                     List<Integer> departmentIds, List<String> empNos) {}
    public record EmpNosRequest(List<String> empNos) {}
    public record HoldRequest(String empNo, String reason) {}
    public record RemarkRequest(String remark) {}
    public record ReasonRequest(String reason) {}

    private static String actor(Authentication a) { return a != null ? a.getName() : "SYSTEM"; }

    // ── config ───────────────────────────────────────────────────────────────

    @GetMapping("/config")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<Map<String, Object>>> config() {
        return ResponseEntity.ok(ApiResponse.success(Map.of(
                "enabled", policy.isEnabled(),
                "enforceFrom", policy.enforceFrom(),
                "legacyPagesVisible", policy.legacyPagesVisible())));
    }

    // ── read ─────────────────────────────────────────────────────────────────

    @GetMapping("/batches")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<BatchView>>> list(@RequestParam String payMonth) {
        return ResponseEntity.ok(ApiResponse.success(process.list(payMonth)));
    }

    @GetMapping("/batches/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:VIEW_ALL')")
    public ResponseEntity<ApiResponse<BatchView>> get(@PathVariable long id) {
        return ResponseEntity.ok(ApiResponse.success(process.view(id)));
    }

    @GetMapping("/batches/{id}/members")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<MemberView>>> members(@PathVariable long id) {
        return ResponseEntity.ok(ApiResponse.success(process.members(id)));
    }

    @GetMapping("/batches/{id}/readiness")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:VIEW_ALL')")
    public ResponseEntity<ApiResponse<ReadinessService.Report>> readiness(@PathVariable long id) {
        return ResponseEntity.ok(ApiResponse.success(process.readiness(id)));
    }

    @GetMapping("/batches/{id}/steps/{key}/review")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:VIEW_ALL')")
    public ResponseEntity<ApiResponse<com.jeevantech.payroll.service.process.StepReviewService.Review>> review(
            @PathVariable long id, @PathVariable String key) {
        return ResponseEntity.ok(ApiResponse.success(stepReview.review(id, key)));
    }

    // ── edits from inside the steps ─────────────────────────────────────────

    @GetMapping("/batches/{id}/steps/{key}/variables")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<com.jeevantech.payroll.service.process.StepEditService.VariableOption>>> variables(
            @PathVariable long id, @PathVariable String key) {
        return ResponseEntity.ok(ApiResponse.success(stepEdit.variables(key)));
    }

    @PostMapping("/batches/{id}/steps/{key}/items")
    @PreAuthorize("hasAuthority('ALLOWANCE_DEDUCTION:CREATE')")
    public ResponseEntity<ApiResponse<Object>> addItems(@PathVariable long id, @PathVariable String key,
            @RequestBody com.jeevantech.payroll.service.process.StepEditService.AddItems body, Authentication a) {
        return ResponseEntity.ok(ApiResponse.success("Added", stepEdit.addItems(id, key, body, actor(a))));
    }

    @DeleteMapping("/batches/{id}/steps/{key}/items/{assignId}/{empNo}")
    @PreAuthorize("hasAuthority('ALLOWANCE_DEDUCTION:DELETE')")
    public ResponseEntity<ApiResponse<Object>> removeItem(@PathVariable long id, @PathVariable String key,
            @PathVariable int assignId, @PathVariable String empNo, Authentication a) {
        stepEdit.removeItem(id, key, assignId, empNo, actor(a));
        return ResponseEntity.ok(ApiResponse.success("Removed"));
    }

    @PostMapping("/batches/{id}/steps/OVERTIME/calculate")
    @PreAuthorize("hasAnyAuthority('OVERTIME_PAYMENT:CREATE', 'OVERTIME:APPROVE', 'PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<Integer>> calculateOvertime(@PathVariable long id,
            @RequestBody(required = false) com.jeevantech.payroll.service.process.StepEditService.OvertimeOptions body,
            Authentication a) {
        int n = stepEdit.calculateOvertime(id, body, actor(a));
        return ResponseEntity.ok(ApiResponse.success("Overtime calculated and saved for " + n + " employee(s)", n));
    }

    @GetMapping("/batches/{id}/events")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<BatchStore.Event>>> events(@PathVariable long id) {
        return ResponseEntity.ok(ApiResponse.success(process.events(id)));
    }

    // ── batch & membership ───────────────────────────────────────────────────

    @PostMapping("/batches")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<CreateResult>> create(@RequestBody CreateBatchRequest r, Authentication auth) {
        CreateResult res = process.createBatch(r.payMonth(), r.name(),
                new PayrollProcessService.Scope(r.branchIds(), r.divisionIds(), r.departmentIds(), r.empNos()),
                r.scopeDesc(), actor(auth));
        return ResponseEntity.ok(ApiResponse.success("Batch created with " + res.added() + " employee(s)", res));
    }

    @PostMapping("/batches/{id}/members")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<List<String>>> addMembers(@PathVariable long id, @RequestBody EmpNosRequest r,
                                                                Authentication auth) {
        List<String> clashed = process.addEmployees(id, r.empNos(), actor(auth));
        return ResponseEntity.ok(ApiResponse.success(
                clashed.isEmpty() ? "Employees added" : clashed.size() + " already in another batch", clashed));
    }

    @PostMapping("/batches/{id}/hold")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<Void>> hold(@PathVariable long id, @RequestBody HoldRequest r, Authentication auth) {
        process.holdBack(id, r.empNo(), r.reason(), actor(auth));
        return ResponseEntity.ok(ApiResponse.success("Employee held back for a later batch", null));
    }

    @PostMapping("/batches/{id}/cancel")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<Void>> cancel(@PathVariable long id, Authentication auth) {
        process.cancelBatch(id, actor(auth));
        return ResponseEntity.ok(ApiResponse.success("Batch cancelled", null));
    }

    // ── steps ────────────────────────────────────────────────────────────────

    @PostMapping("/batches/{id}/sync")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<Integer>> sync(@PathVariable long id, Authentication auth) {
        int n = process.syncAttendance(id, actor(auth));
        return ResponseEntity.accepted().body(ApiResponse.success(
                n == 0 ? "Attendance is already up to date" : "Syncing " + n + " employee(s) in the background", n));
    }

    @PostMapping("/batches/{id}/finalize")
    @PreAuthorize("hasAuthority('MONTHLY_SUMMARY:UPDATE')")
    public ResponseEntity<ApiResponse<FinalizeResult>> finalizeAttendance(@PathVariable long id, Authentication auth) {
        FinalizeResult res = process.finalizeAttendance(id, actor(auth));
        return ResponseEntity.ok(ApiResponse.success(res.failed().isEmpty()
                ? "Attendance finalized" : res.failed().size() + " employee(s) could not be finalized", res));
    }

    @PostMapping("/batches/{id}/steps/{key}/complete")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<Void>> complete(@PathVariable long id, @PathVariable String key,
                                                      @RequestBody(required = false) RemarkRequest r, Authentication auth) {
        process.completeManualStep(id, key, false, r != null ? r.remark() : null, actor(auth));
        return ResponseEntity.ok(ApiResponse.success("Step confirmed", null));
    }

    @PostMapping("/batches/{id}/steps/{key}/not-applicable")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<Void>> notApplicable(@PathVariable long id, @PathVariable String key,
                                                           @RequestBody(required = false) RemarkRequest r, Authentication auth) {
        process.completeManualStep(id, key, true, r != null ? r.remark() : null, actor(auth));
        return ResponseEntity.ok(ApiResponse.success("Step marked not applicable", null));
    }

    @PostMapping("/batches/{id}/steps/{key}/reopen")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<Void>> reopen(@PathVariable long id, @PathVariable String key, Authentication auth) {
        process.reopenManualStep(id, key, actor(auth));
        return ResponseEntity.ok(ApiResponse.success("Step reopened", null));
    }

    // ── run lifecycle ────────────────────────────────────────────────────────

    @PostMapping("/batches/{id}/run")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<PayrollRunResponse>> run(@PathVariable long id, Authentication auth) {
        return ResponseEntity.accepted().body(ApiResponse.success(
                "Payroll run created and computing in the background", process.createRun(id, actor(auth))));
    }

    @PostMapping("/batches/{id}/approve")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<PayrollRunResponse>> approve(@PathVariable long id, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Payroll approved", process.approve(id, actor(auth))));
    }

    @PostMapping("/batches/{id}/unapprove")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<PayrollRunResponse>> unapprove(@PathVariable long id, @RequestBody ReasonRequest r,
                                                                     Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Approval withdrawn", process.unapprove(id, r.reason(), actor(auth))));
    }

    @PostMapping("/batches/{id}/discard-run")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<PayrollRunResponse>> discardRun(@PathVariable long id, @RequestBody ReasonRequest r,
                                                                      Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Run discarded; the batch can be changed again",
                process.discardRun(id, r.reason(), actor(auth))));
    }

    @PostMapping("/batches/{id}/publish")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<PayrollRunResponse>> publish(@PathVariable long id, Authentication auth) {
        return ResponseEntity.accepted().body(ApiResponse.success(
                "Publishing started in the background", process.publish(id, actor(auth))));
    }

    @PostMapping("/batches/{id}/close")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<Void>> close(@PathVariable long id, Authentication auth) {
        process.close(id, actor(auth));
        return ResponseEntity.ok(ApiResponse.success("Batch closed", null));
    }
}
