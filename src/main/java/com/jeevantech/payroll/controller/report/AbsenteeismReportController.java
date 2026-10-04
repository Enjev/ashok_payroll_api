package com.jeevantech.payroll.controller.report;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.report.AbsenteeismReportResponse;
import com.jeevantech.payroll.service.report.AbsenteeismReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/reports/absenteeism")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Attendance and Exception Report", description = "Absenteeism, Late-In, Early-Out, and related exception reports")
public class AbsenteeismReportController {

    private final AbsenteeismReportService absenteeismReportService;

    @GetMapping
    @Operation(summary = "Get Attendance and Exception Report (paginated)")
    @PreAuthorize("hasAuthority('REPORT_ABSENTEEISM:VIEW_ALL')")
    public ResponseEntity<ApiResponse<Page<AbsenteeismReportResponse>>> getAbsenteeismReport(
            @RequestParam String queryType,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "3") int threshold,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) Integer shiftId,
            @RequestParam(required = false) String searchTerm,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size
    ) {
        Pageable pageable = (page != null && size != null)
                ? PageRequest.of(page, PaginationConfig.capSize(size))
                : PageRequest.of(0, Integer.MAX_VALUE);

        Page<AbsenteeismReportResponse> result = absenteeismReportService.getReport(
                queryType, startDate, endDate, threshold,
                branchId, divisionId, departmentId, designationId, categoryId, shiftId, searchTerm,
                pageable);

        return ResponseEntity.ok(
                ApiResponse.success("Attendance and Exception report retrieved successfully", result));
    }

    @GetMapping("/export/pdf")
    @Operation(summary = "Export Attendance and Exception Report as PDF")
    @PreAuthorize("hasAnyAuthority('REPORT_ABSENTEEISM:EXPORT', 'REPORT_ABSENTEEISM:VIEW_ALL')")
    public ResponseEntity<byte[]> exportAbsenteeismReportPdf(
            @RequestParam String queryType,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(defaultValue = "3") int threshold,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) Integer shiftId,
            @RequestParam(required = false) String searchTerm,
            @RequestParam(required = false, defaultValue = "overall") String groupType
    ) {
        byte[] pdfBytes = absenteeismReportService.exportToPdf(
                queryType, startDate, endDate, threshold,
                branchId, divisionId, departmentId, designationId, categoryId, shiftId, searchTerm, groupType);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentDispositionFormData("attachment", "Absenteeism_Report.pdf");

        return ResponseEntity.ok()
                .headers(headers)
                .body(pdfBytes);
    }
}
