package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.EmployeeImportResultDTO;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

public interface EmployeeImportService {

    /**
     * Generates and returns a downloadable Excel template (.xlsx) with:
     * - Sheet 1: Data entry sheet with column headers, tooltips, dropdowns, and a sample row
     * - Sheet 2: Instructions & Rules reference sheet
     */
    byte[] generateTemplate() throws IOException;

    /**
     * Phase 1 — Validate only.
     * Parses the uploaded Excel, runs all 33 validation checks,
     * and returns a result report (row-by-row) WITHOUT saving anything to the DB.
     */
    EmployeeImportResultDTO validateImport(MultipartFile file) throws IOException;

    /**
     * Phase 2 — Confirm & Save.
     * Saves all previously validated VALID rows to the database.
     * @param token  Confirmation token returned by validateImport()
     */
    EmployeeImportResultDTO confirmImport(String token) throws IOException;

    /**
     * Generates a color-coded result Excel file where each row is
     * marked GREEN (VALID) or RED (FAILED) with error details.
     */
    byte[] generateResultExcel(EmployeeImportResultDTO result) throws IOException;
}
