package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.dto.request.salary.PayslipPrintExportRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.salary.PayslipPrintJobResponse;
import com.jeevantech.payroll.dto.response.salary.PayslipPrintPlan;
import com.jeevantech.payroll.security.UserPrincipal;
import com.jeevantech.payroll.service.salary.PayslipGrouping;
import com.jeevantech.payroll.service.salary.PayslipPrintExportService;
import com.jeevantech.payroll.service.salary.PayslipPrintFilter;
import com.jeevantech.payroll.service.salary.PayslipPrintService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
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
import org.springframework.web.bind.annotation.*;

import java.util.HashSet;
import java.util.List;

/**
 * Bulk payslip printing: the month's payslips grouped by division, salary category or
 * accommodation, and one PDF of the lot with two slips per A4 sheet.
 *
 * <p>Its own base path, not under {@code /salary/payslips}: a path such as
 * {@code /salary/payslips/bulk} has the same shape as that controller's {@code /{empNo}/{month}}.</p>
 */
@RestController
@RequestMapping("/api/v1/salary/payslip-print")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Payslip printing", description = "Bulk wage slip PDF, two per A4 sheet")
public class PayslipPrintController {

    private static final String ACCESS = "hasAnyAuthority('PAYSLIP:VIEW_ALL', 'PAYSLIP:EXPORT')";

    private final PayslipPrintService printService;
    private final PayslipPrintExportService exportService;

    @GetMapping("/preview")
    @PreAuthorize("hasAuthority('PAYSLIP:VIEW_ALL')")
    @Operation(summary = "The month's payslips grouped and ordered as they will print")
    public ResponseEntity<ApiResponse<PayslipPrintPlan>> preview(
            @RequestParam String payMonth,
            @RequestParam(required = false) String groupBy,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer salaryCategoryId,
            @RequestParam(required = false) Integer accommodationId,
            @RequestParam(required = false) String search) {
        PayslipPrintFilter filter = new PayslipPrintFilter(payMonth, PayslipGrouping.parse(groupBy), branchId,
                divisionId, departmentId, designationId, salaryCategoryId, accommodationId, search, null);
        return ResponseEntity.ok(ApiResponse.success(printService.plan(filter)));
    }

    @PostMapping("/export")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @PreAuthorize(ACCESS)
    @Operation(summary = "Queue the PDF; poll the job until it is ready")
    public ApiResponse<PayslipPrintJobResponse> start(@Valid @RequestBody PayslipPrintExportRequest r,
                                                      @AuthenticationPrincipal UserPrincipal currentUser) {
        List<String> groups = r.getGroups() == null ? List.of() : r.getGroups();
        PayslipPrintFilter filter = new PayslipPrintFilter(r.getPayMonth(), PayslipGrouping.parse(r.getGroupBy()),
                r.getBranchId(), r.getDivisionId(), r.getDepartmentId(), r.getDesignationId(),
                r.getSalaryCategoryId(), r.getAccommodationId(), r.getSearch(), new HashSet<>(groups));
        return ApiResponse.success("Payslip PDF queued", exportService.start(filter, currentUser.getEmpNo()));
    }

    @GetMapping("/export/{jobId}")
    @PreAuthorize(ACCESS)
    @Operation(summary = "Progress of a payslip PDF job")
    public ApiResponse<PayslipPrintJobResponse> status(@PathVariable Long jobId) {
        return ApiResponse.success(exportService.status(jobId));
    }

    @GetMapping("/export/{jobId}/download")
    @PreAuthorize(ACCESS)
    @Operation(summary = "The finished PDF")
    public ResponseEntity<Resource> download(@PathVariable Long jobId) {
        PayslipPrintExportService.Artifact artifact = exportService.loadArtifact(jobId);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(artifact.bytes().length)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(artifact.filename()).build().toString())
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
                .body(new ByteArrayResource(artifact.bytes()));
    }
}
