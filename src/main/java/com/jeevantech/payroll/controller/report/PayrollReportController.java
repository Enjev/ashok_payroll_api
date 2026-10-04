package com.jeevantech.payroll.controller.report;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.salary.SalaryAbstractResponse;
import com.jeevantech.payroll.dto.response.tams.AttendanceRegisterResponse;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.service.attendance.AttendanceRegisterService;
import com.jeevantech.payroll.service.report.SalaryReportRenderService;
import com.jeevantech.payroll.service.salary.SalaryAbstractService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

/**
 * <h1>Payroll and attendance reports</h1>
 *
 * <p>Two reports, each in three formats:</p>
 *
 * <pre>
 *   GET /api/v1/reports/salary-abstract              JSON  — drives the on-screen table
 *   GET /api/v1/reports/salary-abstract/pdf          PDF   — printable, landscape
 *   GET /api/v1/reports/salary-abstract/csv          CSV   — opens in Excel
 *
 *   GET /api/v1/reports/attendance-register          JSON
 *   GET /api/v1/reports/attendance-register/pdf      PDF   — layout=GRID (default) muster grid,
 *                                                            A4 landscape; layout=DETAILED one
 *                                                            page per employee, A4 portrait
 *   GET /api/v1/reports/attendance-register/csv      CSV   — long form, one row per employee-day
 * </pre>
 *
 * <p>The register's PDF and CSV are deliberately DIFFERENT SHAPES of the same data, because the
 * two are read for different reasons. The PDF reproduces the mill's paper muster roll — one row
 * per employee, one narrow column per calendar day, a short code in each box — which is the
 * document that gets signed. The CSV is long form, one row per employee per day WITH the punch
 * times, because that is what pivots in a spreadsheet and what someone investigating a single
 * disputed day actually needs. Squeezing the times into the grid is what made an earlier version
 * of the PDF unprintable.</p>
 *
 * <p>Every format is built from the SAME service call, so the screen, the print-out and the
 * spreadsheet cannot disagree. The renderers only format; they never re-query or recompute.</p>
 *
 * <h2>A note on the PDF endpoints</h2>
 *
 * <p>They are mapped {@code produces = application/pdf}, which means a caller sending
 * {@code Accept: application/json} gets "no acceptable representation" rather than a PDF. That has
 * bitten this codebase before — the app's shared axios instance pins a JSON Accept header, and
 * testing with curl hides it because curl sends no Accept at all. Any client calling these must set
 * {@code Accept: application/pdf} (or {@code text/csv}) explicitly.</p>
 */
@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Payroll Reports", description = "Salary abstract and attendance register")
public class PayrollReportController {

    private final SalaryAbstractService abstractService;
    private final AttendanceRegisterService registerService;
    private final SalaryReportRenderService renderService;

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  Salary abstract — the month's wage bill, grouped
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    @GetMapping("/salary-abstract")
    @PreAuthorize("hasAuthority('SALARY_ABSTRACT:VIEW_ALL')")
    @Operation(summary = "Salary abstract for a month, grouped by department / division / branch / category")
    public ResponseEntity<ApiResponse<SalaryAbstractResponse>> salaryAbstract(
            @RequestParam String payMonth,
            @RequestParam(defaultValue = "DEPARTMENT") String groupBy,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer salaryCategoryId) {

        SalaryAbstractResponse data = abstractService.build(payMonth, parseGroupBy(groupBy),
                branchId, divisionId, designationId, salaryCategoryId);
        return ResponseEntity.ok(ApiResponse.success("Salary abstract generated", data));
    }

    @GetMapping(value = "/salary-abstract/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAnyAuthority('SALARY_ABSTRACT:EXPORT', 'SALARY_ABSTRACT:VIEW_ALL')")
    @Operation(summary = "Salary abstract as PDF")
    public ResponseEntity<byte[]> salaryAbstractPdf(
            @RequestParam String payMonth,
            @RequestParam(defaultValue = "DEPARTMENT") String groupBy,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer salaryCategoryId) {

        SalaryAbstractResponse data = abstractService.build(payMonth, parseGroupBy(groupBy),
                branchId, divisionId, designationId, salaryCategoryId);
        byte[] pdf = renderService.abstractPdf(data);
        return download(pdf, MediaType.APPLICATION_PDF,
                "Salary-Abstract_" + groupBy.toUpperCase(Locale.ENGLISH) + "_" + payMonth + ".pdf");
    }

    @GetMapping(value = "/salary-abstract/csv", produces = "text/csv")
    @PreAuthorize("hasAnyAuthority('SALARY_ABSTRACT:EXPORT', 'SALARY_ABSTRACT:VIEW_ALL')")
    @Operation(summary = "Salary abstract as CSV")
    public ResponseEntity<byte[]> salaryAbstractCsv(
            @RequestParam String payMonth,
            @RequestParam(defaultValue = "DEPARTMENT") String groupBy,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer salaryCategoryId) {

        SalaryAbstractResponse data = abstractService.build(payMonth, parseGroupBy(groupBy),
                branchId, divisionId, designationId, salaryCategoryId);
        return download(csvBytes(renderService.abstractCsv(data)), MediaType.valueOf("text/csv"),
                "Salary-Abstract_" + groupBy.toUpperCase(Locale.ENGLISH) + "_" + payMonth + ".csv");
    }

    // ═══════════════════════════════════════════════════════════════════════════════════════════
    //  Attendance register — every employee, every day, with punch times
    // ═══════════════════════════════════════════════════════════════════════════════════════════

    /**
     * @param empNos omit for every ACTIVE employee; pass one value for a single employee's register
     */
    @GetMapping("/attendance-register")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE_REGISTER:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_TEAM', 'PAYROLL_RUN:CREATE')")
    @Operation(summary = "Attendance register for a date range, for one employee or all")
    public ResponseEntity<ApiResponse<AttendanceRegisterResponse>> attendanceRegister(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) List<String> empNos) {

        AttendanceRegisterResponse data = registerService.build(fromDate, toDate, empNos);
        return ResponseEntity.ok(ApiResponse.success("Attendance register generated", data));
    }

    @GetMapping(value = "/attendance-register/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAnyAuthority('ATTENDANCE_REGISTER:EXPORT', 'ATTENDANCE_REGISTER:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_TEAM', 'PAYROLL_RUN:CREATE')")
    @Operation(summary = "Attendance register as PDF")
    public ResponseEntity<byte[]> attendanceRegisterPdf(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) List<String> empNos,
            @RequestParam(required = false) String layout) {

        AttendanceRegisterResponse data = registerService.build(fromDate, toDate, empNos);
        SalaryReportRenderService.RegisterLayout chosen =
                SalaryReportRenderService.RegisterLayout.parse(layout);
        byte[] pdf = renderService.registerPdf(data, chosen);
        String suffix = chosen == SalaryReportRenderService.RegisterLayout.DETAILED
                ? "detailed.pdf" : "pdf";
        return download(pdf, MediaType.APPLICATION_PDF, registerFilename(data, empNos, suffix));
    }

    @GetMapping(value = "/attendance-register/csv", produces = "text/csv")
    @PreAuthorize("hasAnyAuthority('ATTENDANCE_REGISTER:EXPORT', 'ATTENDANCE_REGISTER:VIEW_ALL', 'ATTENDANCE_REGISTER:VIEW_TEAM', 'PAYROLL_RUN:CREATE')")
    @Operation(summary = "Attendance register as CSV")
    public ResponseEntity<byte[]> attendanceRegisterCsv(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(required = false) List<String> empNos) {

        AttendanceRegisterResponse data = registerService.build(fromDate, toDate, empNos);
        return download(csvBytes(renderService.registerCsv(data)), MediaType.valueOf("text/csv"),
                registerFilename(data, empNos, "csv"));
    }

    // ── helpers ───────────────────────────────────────────────────────────────────────────────────

    private SalaryAbstractService.GroupBy parseGroupBy(String raw) {
        try {
            return SalaryAbstractService.GroupBy.valueOf(raw.trim().toUpperCase(Locale.ENGLISH));
        } catch (Exception e) {
            throw new ValidationException("groupBy must be one of DEPARTMENT, DIVISION, BRANCH, "
                                          + "CATEGORY — got '" + raw + "'.");
        }
    }

    private String registerFilename(AttendanceRegisterResponse d, List<String> empNos, String ext) {
        String who = (empNos != null && empNos.size() == 1) ? empNos.get(0) : "All";
        return "Attendance-Register_" + who + "_" + d.getFromDate() + "_to_" + d.getToDate() + "." + ext;
    }

    /**
     * A BOM is prepended to CSV so Excel on Windows reads it as UTF-8. Without it, employee names
     * with non-ASCII characters open as mojibake — the file is correct, but every reader sees it
     * wrong, which amounts to the same thing.
     */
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
                // Required for the browser to read the filename off a cross-origin XHR download.
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
                .contentType(type)
                .body(body);
    }
}
