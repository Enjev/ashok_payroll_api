package com.jeevantech.payroll.controller.employee;

import com.jeevantech.payroll.dto.request.employee.EmployeeImportResultDTO;
import com.jeevantech.payroll.service.employee.EmployeeImportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@RestController
@RequestMapping("/api/v1/employees/import")
@Tag(name = "Employee Import", description = "Excel-based bulk employee import with validation")
public class EmployeeImportController {

    private final EmployeeImportService importService;

    public EmployeeImportController(EmployeeImportService importService) {
        this.importService = importService;
    }

    /**
     * Download the official Excel import template.
     * GET /api/v1/employees/import/template
     */
    @Operation(summary = "Download Excel import template with instructions, tooltips, and dropdowns")
    @GetMapping("/template")
    @PreAuthorize("hasAuthority('EMPLOYEE:IMPORT') or hasAnyRole('ADMIN', 'HR')")
    public ResponseEntity<byte[]> downloadTemplate() throws IOException {
        byte[] template = importService.generateTemplate();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"employee_import_template.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(template);
    }

    /**
     * Phase 1: Validate the uploaded Excel file WITHOUT saving to DB.
     * POST /api/v1/employees/import/validate
     */
    @Operation(summary = "Validate uploaded Excel and return row-by-row validation report")
    @PostMapping(value = "/validate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('EMPLOYEE:IMPORT') or hasAnyRole('ADMIN', 'HR')")
    public ResponseEntity<EmployeeImportResultDTO> validateImport(
            @RequestParam("file") MultipartFile file) throws IOException {
        return ResponseEntity.ok(importService.validateImport(file));
    }

    /**
     * Download the color-coded result Excel after validation.
     * POST /api/v1/employees/import/validate/result-excel
     */
    @Operation(summary = "Get color-coded result Excel (GREEN = valid, RED = failed)")
    @PostMapping(value = "/validate/result-excel", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('EMPLOYEE:IMPORT') or hasAnyRole('ADMIN', 'HR')")
    public ResponseEntity<byte[]> downloadResultExcel(
            @RequestParam("file") MultipartFile file) throws IOException {
        EmployeeImportResultDTO result = importService.validateImport(file);
        byte[] resultExcel = importService.generateResultExcel(result);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"employee_import_result.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(resultExcel);
    }

    /**
     * Phase 2: Confirm and save all valid rows to the DB.
     * POST /api/v1/employees/import/confirm/{token}
     */
    @Operation(summary = "Confirm import — saves all valid rows using the token from validation step")
    @PostMapping("/confirm/{token}")
    @PreAuthorize("hasAuthority('EMPLOYEE:IMPORT') or hasAnyRole('ADMIN', 'HR')")
    public ResponseEntity<EmployeeImportResultDTO> confirmImport(
            @PathVariable String token) throws IOException {
        return ResponseEntity.ok(importService.confirmImport(token));
    }
}
