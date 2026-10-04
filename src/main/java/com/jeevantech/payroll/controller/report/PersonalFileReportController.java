package com.jeevantech.payroll.controller.report;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.report.PersonalFileReportResponse;
import com.jeevantech.payroll.security.UserPrincipal;
import com.jeevantech.payroll.service.report.PersonalFileReportService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/employees/{empNo}/personal-file")
@RequiredArgsConstructor
public class PersonalFileReportController {

    private final PersonalFileReportService personalFileReportService;

    /**
     * Serves the cached "Export Report" PDF, generating it on first request.
     * Same access rule as viewing the employee record itself — this is a
     * derived view of that record, not a separate permission surface.
     */
    @GetMapping
    @PreAuthorize("hasAuthority('EMPLOYEE:VIEW_ALL') or (hasAuthority('EMPLOYEE:VIEW_OWN') and #empNo == authentication.principal.empNo)")
    public ApiResponse<PersonalFileReportResponse> getReport(
            @PathVariable String empNo,
            @RequestParam String lang,
            @AuthenticationPrincipal UserPrincipal currentUser) {
        return ApiResponse.success(personalFileReportService.getOrGenerate(empNo, lang, currentUser.getEmpNo()));
    }

    /**
     * Streams the pack itself, generating it first if nothing is cached.
     *
     * <p>The GET above returns a presigned storage URL, and the UI used to hand that
     * straight to {@code window.open} — which opened the PDF in a new tab instead of
     * saving it, and on https only got as far as a certificate error, since storage is
     * served over plain http from a host with no valid certificate. Serving the bytes
     * from here keeps it same-origin, makes it an actual download via
     * Content-Disposition, and names the file properly.
     *
     * <p>Same access rule as the GET: this is the same information, only as bytes.
     */
    @GetMapping("/download")
    @PreAuthorize("hasAuthority('EMPLOYEE:VIEW_ALL') or (hasAuthority('EMPLOYEE:VIEW_OWN') and #empNo == authentication.principal.empNo)")
    public ResponseEntity<Resource> download(
            @PathVariable String empNo,
            @RequestParam String lang,
            @AuthenticationPrincipal UserPrincipal currentUser) {
        PersonalFileReportService.GeneratedReport report =
                personalFileReportService.downloadOrGenerate(empNo, lang, currentUser.getEmpNo());
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(report.pdf().length)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(report.filename()).build().toString())
                .body(new ByteArrayResource(report.pdf()));
    }

    /**
     * Whether a report is already cached for this employee and language, and when it was
     * generated — without generating one. Lets the detail page show "last generated ..."
     * on load; hitting the GET above for that would render a report on every first view.
     */
    @GetMapping("/status")
    @PreAuthorize("hasAuthority('EMPLOYEE:VIEW_ALL') or (hasAuthority('EMPLOYEE:VIEW_OWN') and #empNo == authentication.principal.empNo)")
    public ApiResponse<PersonalFileReportResponse> status(
            @PathVariable String empNo,
            @RequestParam String lang) {
        return ApiResponse.success(personalFileReportService.peek(empNo, lang));
    }

    /**
     * Forces a fresh PDF, overwriting the cached one — gated at the same level as
     * other employee-record mutations since it isn't a read-only action.
     */
    @PostMapping("/regenerate")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:EXPORT', 'EMPLOYEE:UPDATE')")
    public ApiResponse<PersonalFileReportResponse> regenerate(
            @PathVariable String empNo,
            @RequestParam String lang,
            @AuthenticationPrincipal UserPrincipal currentUser) {
        return ApiResponse.success(personalFileReportService.regenerate(empNo, lang, currentUser.getEmpNo()));
    }
}
