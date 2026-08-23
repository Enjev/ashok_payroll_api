package com.jeevantech.payroll.controller.report;

import com.jeevantech.payroll.dto.request.report.PersonalFileBulkExportRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.report.PersonalFileBulkJobResponse;
import com.jeevantech.payroll.security.UserPrincipal;
import com.jeevantech.payroll.service.report.PersonalFileBulkExportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Bulk personal-file export. Separate from {@code PersonalFileReportController} because
 * these routes aren't scoped to a single employee.
 *
 * <p>Asynchronous by necessity: a single report is about a second, but a run across the
 * whole workforce is minutes, so the POST returns a job id and the client polls. See
 * {@link PersonalFileBulkExportService} for why the run itself is deliberately sequential.
 */
@RestController
@RequestMapping("/api/v1/employees/personal-file/bulk")
@RequiredArgsConstructor
public class PersonalFileBulkExportController {

    private final PersonalFileBulkExportService bulkExportService;

    /**
     * Queues a run. 202 rather than 200 — the work hasn't happened yet, only been accepted.
     *
     * <p>Gated on EMPLOYEE:UPDATE, matching single-report regeneration: this writes new
     * PDFs and can overwrite cached ones, so it isn't a read-only action.
     */
    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    public ApiResponse<PersonalFileBulkJobResponse> start(
            @Valid @RequestBody PersonalFileBulkExportRequest request,
            @AuthenticationPrincipal UserPrincipal currentUser) {
        return ApiResponse.success("Bulk export queued", bulkExportService.start(
                request.getEmpNos(), request.getLang(), request.isForceRegenerate(),
                currentUser.getEmpNo()));
    }

    /**
     * Progress poll. Read-only, so it only needs the permission to view employees —
     * a user who can see the roster can see how an export over it is going.
     */
    @GetMapping("/{jobId}")
    @PreAuthorize("hasAuthority('EMPLOYEE:VIEW_ALL')")
    public ApiResponse<PersonalFileBulkJobResponse> status(@PathVariable Long jobId) {
        return ApiResponse.success(bulkExportService.status(jobId));
    }
}
