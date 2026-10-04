package com.jeevantech.payroll.dto.request.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Response returned by both phases of an Excel import.
 * Validation: totalRows / validRows / failedRows / skippedRows (existing employee numbers).
 * Confirm: totalRows / createdRows / skippedRows (already existing) / failedRows, with a per-row
 * status (CREATED, SKIPPED_EXISTING, FAILED) and reasons in each row's errors.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeImportResultDTO {

    private int totalRows;
    private int validRows;
    private int failedRows;

    /** Validation: rows whose employee number already exists (they will be skipped on confirm). */
    private int skippedRows;

    /** Confirm: employees actually created (as DRAFT). */
    private int createdRows;

    /** Token used to confirm the import. Only present when validRows > 0. */
    private String confirmationToken;

    private List<EmployeeImportRowDTO> rows;

    /** Human-readable summary message */
    private String message;
}
