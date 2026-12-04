package com.jeevantech.payroll.controller.report;

import com.jeevantech.payroll.dto.request.salary.PayrollPaymentRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse;
import com.jeevantech.payroll.service.report.PayrollDocumentFileService;
import com.jeevantech.payroll.service.report.PayrollDocumentFileService.Document;
import com.jeevantech.payroll.service.report.PayrollDocumentService;
import com.jeevantech.payroll.service.report.PayrollPaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Monthly payroll documents: bank NEFT, bank transfer, cash payment, ESI upload, PF ECR upload and the
 * PF &amp; ESI abstract. PDF and Excel clients must send the matching {@code Accept} header.
 */
@RestController
@RequestMapping("/api/v1/reports/payroll-documents")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Payroll Documents", description = "Bank, ESI and PF documents for a payroll month")
public class PayrollDocumentController {

    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

    private final PayrollDocumentService documentService;
    private final PayrollDocumentFileService fileService;
    private final PayrollPaymentService paymentService;

    @PostMapping("/mark-paid")
    @PreAuthorize("hasAuthority('REPORT_PAYROLL_DOCS:VIEW_ALL') and hasAuthority('PAYMENT_DISTRIBUTION:CREATE')")
    @Operation(summary = "Record the salary on the documents as paid, with both bank accounts")
    public ResponseEntity<ApiResponse<Integer>> markPaid(@Valid @RequestBody PayrollPaymentRequest request) {
        int count = paymentService.markPaid(request);
        return ResponseEntity.ok(ApiResponse.success("Recorded " + count + " salary payment(s)", count));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('REPORT_PAYROLL_DOCS:VIEW_ALL')")
    @Operation(summary = "Preview of every payroll document for a month, with anything left out")
    public ResponseEntity<ApiResponse<PayrollDocumentsResponse>> preview(
            @RequestParam String payMonth,
            @RequestParam(required = false) Long runId,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(defaultValue = "false") boolean includeDraft,
            @RequestParam(required = false) Integer standardDays,
            @RequestParam(required = false) Integer companyBankAccountId) {
        return ResponseEntity.ok(ApiResponse.success("Payroll documents prepared",
                documentService.build(payMonth, runId, branchId, includeDraft,
                standardDays, companyBankAccountId)));
    }

    @GetMapping(value = "/{document}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAuthority('REPORT_PAYROLL_DOCS:EXPORT')")
    @Operation(summary = "One payroll document as PDF")
    public ResponseEntity<byte[]> pdf(
            @PathVariable String document,
            @RequestParam String payMonth,
            @RequestParam(required = false) Long runId,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(defaultValue = "false") boolean includeDraft,
            @RequestParam(required = false) Integer standardDays,
            @RequestParam(required = false) Integer companyBankAccountId) {
        Document doc = Document.parse(document);
        PayrollDocumentsResponse data = documentService.build(payMonth, runId, branchId, includeDraft,
                standardDays, companyBankAccountId);
        fileService.requireContent(doc, data);
        return download(fileService.pdf(doc, data), MediaType.APPLICATION_PDF, filename(doc, data, runId, "pdf"));
    }

    @GetMapping(value = "/{document}/xlsx", produces = XLSX)
    @PreAuthorize("hasAuthority('REPORT_PAYROLL_DOCS:EXPORT')")
    @Operation(summary = "One payroll document as Excel (not offered for the abstract)")
    public ResponseEntity<byte[]> excel(
            @PathVariable String document,
            @RequestParam String payMonth,
            @RequestParam(required = false) Long runId,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(defaultValue = "false") boolean includeDraft,
            @RequestParam(required = false) Integer standardDays,
            @RequestParam(required = false) Integer companyBankAccountId) {
        Document doc = Document.parse(document);
        PayrollDocumentsResponse data = documentService.build(payMonth, runId, branchId, includeDraft,
                standardDays, companyBankAccountId);
        fileService.requireContent(doc, data);
        return download(fileService.excel(doc, data), MediaType.valueOf(XLSX), filename(doc, data, runId, "xlsx"));
    }

    private static String filename(Document doc, PayrollDocumentsResponse d, Long runId, String ext) {
        return doc.fileStem() + "_" + d.getPayMonth()
                + (runId == null ? "" : "_Run-" + runId)
                + (d.isHasDraft() ? "_SAMPLE" : "") + "." + ext;
    }

    private static ResponseEntity<byte[]> download(byte[] body, MediaType type, String filename) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, HttpHeaders.CONTENT_DISPOSITION)
                .contentType(type)
                .body(body);
    }
}
