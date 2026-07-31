package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.dto.request.salary.SalaryCalculationRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.salary.SalaryPreviewResponse;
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

    @PostMapping("/preview")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:VIEW_ALL', 'SALARY_ASSIGNMENT:CREATE')")
    public ResponseEntity<ApiResponse<List<SalaryPreviewResponse>>> calculatePreview(
            @Valid @RequestBody SalaryCalculationRequest request) {

        List<SalaryPreviewResponse> previews = salaryCalculationService.calculatePreview(request);
        return ResponseEntity.ok(ApiResponse.<List<SalaryPreviewResponse>>builder()
                .status("success")
                .message("Salary preview calculated successfully")
                .data(previews)
                .build());
    }

    @PostMapping("/process")
    @PreAuthorize("hasAuthority('SALARY_ASSIGNMENT:CREATE')")
    public ResponseEntity<ApiResponse<Void>> processPayroll(
            @Valid @RequestBody SalaryCalculationRequest request,
            Authentication authentication) {

        String currentUser = authentication != null ? authentication.getName() : "SYSTEM";
        salaryCalculationService.processPayroll(request, currentUser);

        return ResponseEntity.ok(ApiResponse.<Void>builder()
                .status("success")
                .message("Payroll processed and saved successfully")
                .build());
    }

    @GetMapping("/processed-status")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:VIEW_ALL', 'SALARY_ASSIGNMENT:CREATE')")
    public ResponseEntity<ApiResponse<List<String>>> getProcessedStatus(
            @RequestParam String payMonth) {
        List<String> processedEmployees = salaryCalculationService.getProcessedEmployees(payMonth);
        return ResponseEntity.ok(ApiResponse.<List<String>>builder()
                .status("success")
                .message("Fetched processed status")
                .data(processedEmployees)
                .build());
    }
}
