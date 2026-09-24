package com.jeevantech.payroll.controller.report;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.report.CurrentSalaryReportResponse;
import com.jeevantech.payroll.service.report.CurrentSalaryReportService;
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
@RequestMapping("/api/v1/reports/current-salary-detail-report")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Current Salary Detail Report", description = "APIs for employee current salary details report")
public class CurrentSalaryReportController {

    private final CurrentSalaryReportService currentSalaryReportService;

    @GetMapping
    @Operation(summary = "Get Current Salary Detail Report")
    @PreAuthorize("hasAuthority('ATTENDANCE:VIEW_ALL') or hasAuthority('SALARY:VIEW_ALL')")
    public ResponseEntity<ApiResponse<CurrentSalaryReportResponse>> getCurrentSalaryReport(
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer salaryCategoryId,
            @RequestParam(required = false) String grade,
            @RequestParam(required = false) String searchTerm) {

        CurrentSalaryReportResponse data = currentSalaryReportService.getCurrentSalaryReport(
                branchId,
                divisionId,
                departmentId,
                designationId,
                salaryCategoryId,
                grade,
                searchTerm);

        return ResponseEntity.ok(ApiResponse.success("Current salary detail report retrieved successfully", data));
    }
}
