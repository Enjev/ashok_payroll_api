package com.jeevantech.payroll.controller.payroll;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.payroll.PayrollAutomationService;
import com.jeevantech.payroll.service.system.JobRunService;
import com.jeevantech.payroll.service.system.RateLimitService;
import com.jeevantech.payroll.entity.system.JobRun;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/payroll/automation")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Payroll Automation", description = "Generate payslips from monthly attendance")
public class PayrollAutomationController {

    private final PayrollAutomationService payrollAutomationService;
    private final RateLimitService rateLimitService;
    private final JobRunService jobRunService;

    @PostMapping("/generate")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:CREATE', 'PAYSLIP:VIEW_ALL')")
    @Operation(summary = "Create DRAFT payslips from monthly attendance summaries for yyyy-MM")
    public ResponseEntity<ApiResponse<Map<String, Object>>> generate(
            @RequestParam int year,
            @RequestParam int month,
            Principal principal) {
        rateLimitService.checkBatchTriggerRateLimit(principal.getName());
        
        String payMonth = String.format("%04d-%02d", year, month);
        JobRun run = jobRunService.startJobRun("PAYROLL_AUTOMATION", payMonth, "MANUAL", principal.getName());
        
        int created = 0;
        try {
            created = payrollAutomationService.generateDraftPayslipsForMonth(year, month);
            jobRunService.finishJobRun(run.getId(), "COMPLETED", created, created, 0, 0, null);
        } catch (Exception e) {
            jobRunService.finishJobRun(run.getId(), "FAILED", created, created, 0, 0, "Fatal error: " + e.getMessage());
            throw e;
        }

        return ResponseEntity.ok(ApiResponse.success(
                Map.of("payMonth", payMonth, "payslipsCreated", created, "runId", run.getId())));
    }
}
