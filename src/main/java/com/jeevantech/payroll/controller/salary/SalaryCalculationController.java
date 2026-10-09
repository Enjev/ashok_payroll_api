package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.dto.request.salary.SalaryCalculationRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.salary.PayrollEligibilityResponse;
import com.jeevantech.payroll.dto.response.salary.SalaryPreviewResponse;
import com.jeevantech.payroll.service.salary.PayrollRunService;
import com.jeevantech.payroll.service.salary.SalaryCalculationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/payroll/salary-calculation")
@RequiredArgsConstructor
public class SalaryCalculationController {

    private final SalaryCalculationService salaryCalculationService;
    private final PayrollRunService payrollRunService;

    @PostMapping("/preview")
    @PreAuthorize("hasAnyAuthority('PAYROLL_RUN:VIEW_ALL', 'PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<List<SalaryPreviewResponse>>> calculatePreview(
            @Valid @RequestBody SalaryCalculationRequest request) {

        List<SalaryPreviewResponse> previews = salaryCalculationService.calculatePreview(request);
        return ResponseEntity.ok(ApiResponse.<List<SalaryPreviewResponse>>builder()
                .status("success")
                .message("Salary preview calculated successfully")
                .data(previews)
                .build());
    }


    /**
     * Can payroll be run for this month, and if not, exactly what needs fixing?
     *
     * <p>This drives the UI gate: the Calculate / Run Payroll action stays disabled until
     * {@code canRun} is true, showing {@code blockingReason} and the named employees rather than a
     * generic error after the fact.</p>
     *
     * <p><b>The hard prerequisite is attendance finalization.</b> A production run refuses to compute
     * on DRAFT attendance. Previously the run silently degraded the entire month onto unapproved
     * records when even one employee was unfinalized, and nothing surfaced that.</p>
     */
    @GetMapping("/eligibility")
    @PreAuthorize("hasAnyAuthority('PAYROLL_RUN:VIEW_ALL', 'PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<PayrollEligibilityResponse>> checkEligibility(
            @RequestParam String payMonth,
            @RequestParam(required = false) List<String> empIds,
            @RequestParam(defaultValue = "FULL_RUN") String runType) {

        PayrollEligibilityResponse eligibility =
                salaryCalculationService.checkEligibility(payMonth, empIds, runType);

        return ResponseEntity.ok(ApiResponse.<PayrollEligibilityResponse>builder()
                .status("success")
                .message(eligibility.isCanRun()
                        ? "Payroll can be run for " + payMonth
                        : "Payroll is blocked for " + payMonth + ": " + eligibility.getBlockingReason())
                .data(eligibility)
                .build());
    }

    @GetMapping("/processed-status")
    @PreAuthorize("hasAnyAuthority('PAYROLL_RUN:VIEW_ALL', 'PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<List<String>>> getProcessedStatus(
            @RequestParam String payMonth) {
        return ResponseEntity.ok(ApiResponse.<List<String>>builder()
                .status("success")
                .message("Fetched processed employees")
                .data(payrollRunService.getProcessedEmployees(payMonth))
                .build());
    }

    @GetMapping("/in-run-status")
    @PreAuthorize("hasAnyAuthority('PAYROLL_RUN:VIEW_ALL', 'PAYROLL_RUN:CREATE')")
    public ResponseEntity<ApiResponse<java.util.Map<String, java.util.Map<String, Object>>>> getInRunStatus(
            @RequestParam String payMonth) {
        return ResponseEntity.ok(ApiResponse.<java.util.Map<String, java.util.Map<String, Object>>>builder()
                .status("success")
                .message("Fetched employees in unpublished runs")
                .data(payrollRunService.getEmployeesInOpenRuns(payMonth))
                .build());
    }
}
