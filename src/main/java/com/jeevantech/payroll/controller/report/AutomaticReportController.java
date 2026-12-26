package com.jeevantech.payroll.controller.report;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.report.AutomaticReportResponse;
import com.jeevantech.payroll.dto.response.report.ReportDeviceOption;
import com.jeevantech.payroll.service.report.AutomaticReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/reports/automatic-report")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Automatic Report", description = "APIs for raw biometric punch automatic report")
public class AutomaticReportController {

    private final AutomaticReportService automaticReportService;

    @GetMapping
    @Operation(summary = "Get Automatic Report raw biometric punch records")
    @PreAuthorize("hasAuthority('REPORT_AUTOMATIC:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<AutomaticReportResponse>>> getAutomaticReport(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer salaryCategoryId,
            @RequestParam(required = false) Integer shiftId,
            @RequestParam(required = false) String punchDirection,
            @RequestParam(required = false) String searchTerm,
            @RequestParam(required = false) Long deviceId) {

        List<AutomaticReportResponse> data = automaticReportService.getAutomaticReport(
                startDate,
                endDate,
                branchId,
                divisionId,
                departmentId,
                designationId,
                salaryCategoryId,
                shiftId,
                punchDirection,
                searchTerm,
                deviceId);

        return ResponseEntity.ok(ApiResponse.success("Automatic report retrieved successfully", data));
    }

    @GetMapping("/devices")
    @Operation(summary = "Machines the biometric report can be filtered by")
    @PreAuthorize("hasAuthority('REPORT_AUTOMATIC:VIEW_ALL')")
    public ResponseEntity<ApiResponse<List<ReportDeviceOption>>> devices() {
        return ResponseEntity.ok(ApiResponse.success("Machines retrieved", automaticReportService.deviceOptions()));
    }
}
