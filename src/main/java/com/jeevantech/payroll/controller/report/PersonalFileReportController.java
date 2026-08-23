package com.jeevantech.payroll.controller.report;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.report.PersonalFileReportResponse;
import com.jeevantech.payroll.security.UserPrincipal;
import com.jeevantech.payroll.service.report.PersonalFileReportService;
import lombok.RequiredArgsConstructor;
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
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    public ApiResponse<PersonalFileReportResponse> regenerate(
            @PathVariable String empNo,
            @RequestParam String lang,
            @AuthenticationPrincipal UserPrincipal currentUser) {
        return ApiResponse.success(personalFileReportService.regenerate(empNo, lang, currentUser.getEmpNo()));
    }
}
