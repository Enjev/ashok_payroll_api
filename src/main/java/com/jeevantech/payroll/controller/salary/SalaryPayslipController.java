package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.salary.PayslipReportService;
import com.jeevantech.payroll.service.salary.SalaryPayslipService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/salary/payslips")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Payslips", description = "Manual payslip entry")
public class SalaryPayslipController {

    private final SalaryPayslipService payslipService;
    private final PayslipReportService payslipReportService;

    // ═════════════════════════════════════════════════════════════════════════
    //  WAGE SLIP PDF — Form 25-B / Form No. VI (Rule 7(1)) / Form No. 15
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Download an employee's statutory wage slip for a pay month as a PDF.
     *
     * <p>Rendered from the {@code emp_payslip} snapshot taken at publish, so it reproduces exactly
     * what the employee was paid even if salary structures, benefit norms or attendance have since
     * changed.</p>
     *
     * <p>Returns 404 when the month has not been published for that employee. A payslip only exists
     * once a run is published — generating one from a preview would look official while being
     * unpayable, so it is deliberately refused.</p>
     */
    @GetMapping(value = "/{empNo}/{payMonth}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAnyAuthority('PAYSLIP:VIEW_ALL', 'PAYSLIP:EXPORT') or (hasAuthority('PAYSLIP:VIEW_OWN') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "Download the statutory wage slip (PDF)")
    public ResponseEntity<byte[]> downloadPayslipPdf(@PathVariable String empNo,
                                                     @PathVariable String payMonth) {
        byte[] pdf = payslipReportService.renderPayslipPdf(empNo, payMonth);
        String filename = payslipReportService.filenameFor(empNo, payMonth);

        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                // The browser must be able to read the filename off a cross-origin XHR download.
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    /**
     * Same slip, addressed by payslip id — used from the payroll-run entry list.
     *
     * <p>Prefixed {@code /by-id/} deliberately: a bare {@code /{payslipId}/pdf} has the same shape
     * as the existing {@code /{empNo}/{month}} mapping. Spring would resolve it by pattern
     * specificity, but relying on that is fragile and makes the API confusing to read.</p>
     */
    @GetMapping(value = "/by-id/{payslipId}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAnyAuthority('PAYSLIP:VIEW_ALL', 'PAYSLIP:EXPORT') or (hasAuthority('PAYSLIP:VIEW_OWN') and @ownershipGuard.isSelf(authentication, @empPayslipRepository.findById(#payslipId).orElse(null)?.employee?.empNo))")
    @Operation(summary = "Download the statutory wage slip by payslip id (PDF)")
    public ResponseEntity<byte[]> downloadPayslipPdfById(@PathVariable Long payslipId) {
        byte[] pdf = payslipReportService.renderPayslipPdfById(payslipId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"Wage-Slip.pdf\"")
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf);
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('PAYSLIP:VIEW_ALL', 'PAYSLIP:VIEW_OWN')")
    @Operation(summary = "List payslips")
    public ResponseEntity<ApiResponse<Map<String, Object>>> list(
            @RequestParam(required = false) String empNo,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer salaryCategoryId,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) Integer accommodationId,
            @RequestParam(required = false) Integer accommodation,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        org.springframework.security.core.Authentication auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        boolean isViewAll = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("PAYSLIP:VIEW_ALL"));
        if (!isViewAll) {
            if (auth != null && auth.getPrincipal() instanceof com.jeevantech.payroll.security.UserPrincipal) {
                empNo = ((com.jeevantech.payroll.security.UserPrincipal) auth.getPrincipal()).getEmpNo();
            } else {
                throw new org.springframework.security.access.AccessDeniedException("Missing principal");
            }
        }
        var p = payslipService.list(empNo, month, branchId, divisionId, departmentId, designationId, salaryCategoryId,
                gender, accommodationId != null ? accommodationId : accommodation, PageRequest.of(page, PaginationConfig.capSize(size), Sort.by(Sort.Direction.DESC, "payMonth")));
        Map<String, Object> body = new HashMap<>();
        body.put("content", p.getContent());
        body.put("totalElements", p.getTotalElements());
        return ResponseEntity.ok(ApiResponse.success(body));
    }

    @GetMapping("/history/{empNo}/year/{startYear}")
    @PreAuthorize("hasAuthority('PAYSLIP:VIEW_ALL') or (hasAuthority('PAYSLIP:VIEW_OWN') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "One employee's payslips for a financial year (April to March)")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> financialYear(
            @PathVariable String empNo,
            @PathVariable int startYear) {
        return ResponseEntity.ok(ApiResponse.success(payslipService.financialYear(empNo, startYear)));
    }

    @GetMapping("/{empNo}/{month}")
    @PreAuthorize("hasAuthority('PAYSLIP:VIEW_ALL') or (hasAuthority('PAYSLIP:VIEW_OWN') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "Get payslip")
    public ResponseEntity<ApiResponse<Map<String, Object>>> one(
            @PathVariable String empNo,
            @PathVariable String month) {
        return ResponseEntity.ok(ApiResponse.success(payslipService.get(empNo, month)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PAYSLIP:CREATE')")
    @Operation(summary = "Create payslip (manual)")
    public ResponseEntity<ApiResponse<Map<String, Object>>> create(@RequestBody Map<String, Object> body) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> lines = (List<Map<String, Object>>) body.get("lines");
        @SuppressWarnings("unchecked")
        Map<String, Object> header = (Map<String, Object>) body.get("header");
        return ResponseEntity.ok(ApiResponse.success("Created",
                payslipService.createManual(
                        (String) body.get("empNo"),
                        (String) body.get("payMonth"),
                        header != null ? header : Map.of(),
                        lines != null ? lines : List.of())));
    }

    @PutMapping("/{id}/publish")
    @PreAuthorize("hasAuthority('PAYSLIP:CREATE')")
    @Operation(summary = "Publish payslip")
    public ResponseEntity<ApiResponse<Map<String, Object>>> publish(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(payslipService.publish(id)));
    }
}
