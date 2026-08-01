package com.jeevantech.payroll.controller.payroll;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.payroll.PayrollAutomationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/payroll/automation")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Payroll Automation", description = "Generate payslips from monthly attendance")
public class PayrollAutomationController {

    private final PayrollAutomationService payrollAutomationService;

    @PostMapping("/generate")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:CREATE', 'PAYSLIP:VIEW_ALL')")
    @Operation(summary = "Create DRAFT payslips from monthly attendance summaries for yyyy-MM")
    public ResponseEntity<ApiResponse<Map<String, Object>>> generate(
            @RequestParam int year,
            @RequestParam int month) {
        int created = payrollAutomationService.generateDraftPayslipsForMonth(year, month);
        String payMonth = String.format("%04d-%02d", year, month);
        return ResponseEntity.ok(ApiResponse.success(
                Map.of("payMonth", payMonth, "payslipsCreated", created)));
    }
}
