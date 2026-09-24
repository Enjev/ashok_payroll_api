package com.jeevantech.payroll.controller.report;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.report.AllowanceDeductionReportResponse;
import com.jeevantech.payroll.service.report.AllowanceDeductionReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports/allowance-deduction-periodical-report")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Allowance & Deduction Periodical Report", description = "Report APIs for employee allowances and deductions")
public class AllowanceDeductionReportController {

    private final AllowanceDeductionReportService reportService;

    @GetMapping
    @Operation(summary = "Get Allowance & Deduction Periodical Report records")
    @PreAuthorize("hasAnyAuthority('ALLOWANCE_DEDUCTION:VIEW_ALL', 'SALARY:VIEW_ALL', 'ATTENDANCE:VIEW_ALL', 'REPORTS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<AllowanceDeductionReportResponse>> getAllowanceDeductionReport(
            @RequestParam(required = false) String payMonth,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) String accommodation,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) String variableType,
            @RequestParam(required = false) Integer variableId,
            @RequestParam(required = false) String variableName,
            @RequestParam(required = false) String searchTerm) {

        AllowanceDeductionReportResponse data = reportService.getAllowanceDeductionReport(
                payMonth,
                branchId,
                divisionId,
                departmentId,
                designationId,
                gender,
                accommodation,
                categoryId,
                variableType,
                variableId,
                variableName,
                searchTerm);

        return ResponseEntity.ok(ApiResponse.success("Allowance & deduction report retrieved successfully", data));
    }
}
