package com.jeevantech.payroll.controller.report;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.report.SalaryReportResponse;
import com.jeevantech.payroll.service.report.SalaryReportRenderService;
import com.jeevantech.payroll.service.report.SalaryReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/**
 * Per-employee salary report for a month, in three formats built from one service call so the screen,
 * the print-out and the spreadsheet cannot disagree.
 *
 * <pre>
 *   GET /api/v1/reports/salary-report        JSON
 *   GET /api/v1/reports/salary-report/pdf    PDF  (landscape; SAMPLE watermark when unpublished rows)
 *   GET /api/v1/reports/salary-report/csv    CSV  (opens in Excel)
 * </pre>
 *
 * <p>The PDF and CSV endpoints are {@code produces}-restricted, so clients must send
 * {@code Accept: application/pdf} / {@code text/csv} (see PayrollReportController).</p>
 */
@RestController
@RequestMapping("/api/v1/reports/salary-report")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Salary Report", description = "Per-employee monthly salary report")
public class SalaryReportController {

    private final SalaryReportService reportService;
    private final SalaryReportRenderService renderService;

    @GetMapping
    @PreAuthorize("hasAuthority('REPORT_SALARY:VIEW_ALL')")
    @Operation(summary = "Salary report for a month, one row per employee")
    public ResponseEntity<ApiResponse<SalaryReportResponse>> salaryReport(
            @RequestParam String payMonth,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer salaryCategoryId,
            @RequestParam(required = false) String searchTerm) {

        SalaryReportResponse data = reportService.build(payMonth, branchId, divisionId, departmentId,
                designationId, salaryCategoryId, searchTerm);
        return ResponseEntity.ok(ApiResponse.success("Salary report generated", data));
    }

    @GetMapping(value = "/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAnyAuthority('REPORT_SALARY:EXPORT', 'REPORT_SALARY:VIEW_ALL')")
    @Operation(summary = "Salary report as PDF")
    public ResponseEntity<byte[]> salaryReportPdf(
            @RequestParam String payMonth,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer salaryCategoryId,
            @RequestParam(required = false) String searchTerm) {

        SalaryReportResponse data = reportService.build(payMonth, branchId, divisionId, departmentId,
                designationId, salaryCategoryId, searchTerm);
        return download(renderService.salaryReportPdf(data), MediaType.APPLICATION_PDF,
                "Salary-Report_" + payMonth + ".pdf");
    }

    @GetMapping(value = "/csv", produces = "text/csv")
    @PreAuthorize("hasAnyAuthority('REPORT_SALARY:EXPORT', 'REPORT_SALARY:VIEW_ALL')")
    @Operation(summary = "Salary report as CSV")
    public ResponseEntity<byte[]> salaryReportCsv(
            @RequestParam String payMonth,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer salaryCategoryId,
            @RequestParam(required = false) String searchTerm) {

        SalaryReportResponse data = reportService.build(payMonth, branchId, divisionId, departmentId,
                designationId, salaryCategoryId, searchTerm);
        return download(csvBytes(renderService.salaryReportCsv(data)), MediaType.valueOf("text/csv"),
                "Salary-Report_" + payMonth + ".csv");
    }

    /** UTF-8 BOM so Excel on Windows reads employee names correctly. */
    private byte[] csvBytes(String csv) {
        byte[] body = csv.getBytes(StandardCharsets.UTF_8);
        byte[] out = new byte[body.length + 3];
        out[0] = (byte) 0xEF; out[1] = (byte) 0xBB; out[2] = (byte) 0xBF;
        System.arraycopy(body, 0, out, 3, body.length);
        return out;
    }

    private ResponseEntity<byte[]> download(byte[] body, MediaType type, String filename) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
                .contentType(type)
                .body(body);
    }
}
