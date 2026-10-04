package com.jeevantech.payroll.controller.report;

import com.jeevantech.payroll.dto.request.report.PersonalFileBulkExportRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.report.PersonalFileBulkJobResponse;
import com.jeevantech.payroll.security.UserPrincipal;
import com.jeevantech.payroll.service.report.PersonalFileBulkExportService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:EXPORT', 'EMPLOYEE:UPDATE')")
    public ApiResponse<PersonalFileBulkJobResponse> start(
            @Valid @RequestBody PersonalFileBulkExportRequest request,
            @AuthenticationPrincipal UserPrincipal currentUser) {
        return ApiResponse.success("Bulk export queued", bulkExportService.start(
                request.getEmpNos(), request.getLang(), request.isForceRegenerate(),
                currentUser.getEmpNo()));
    }

    /**
     * Streams the finished archive.
     *
     * <p>The status response also carries a presigned storage URL, but a browser can't use
     * it: storage is served over plain http and the app over https, and an insecure
     * download from a secure page is blocked outright — the click did nothing. Serving the
     * bytes here keeps the download same-origin and on https, and sets a real filename
     * instead of leaving the browser to invent one from a signed URL.
     */
    @GetMapping("/{jobId}/download")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:EXPORT', 'EMPLOYEE:VIEW_ALL')")
    public ResponseEntity<Resource> download(@PathVariable Long jobId) {
        PersonalFileBulkExportService.BulkArtifact artifact = bulkExportService.loadArtifact(jobId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/zip"))
                .contentLength(artifact.bytes().length)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(artifact.filename()).build().toString())
                .body(new ByteArrayResource(artifact.bytes()));
    }

    /**
     * Progress poll. Read-only, so it only needs the permission to view employees —
     * a user who can see the roster can see how an export over it is going.
     */
    @GetMapping("/{jobId}")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:EXPORT', 'EMPLOYEE:VIEW_ALL')")
    public ApiResponse<PersonalFileBulkJobResponse> status(@PathVariable Long jobId) {
        return ApiResponse.success(bulkExportService.status(jobId));
    }
}
