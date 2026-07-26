package com.jeevantech.payroll.dto.request.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Response returned after the validation phase of an Excel import.
 * Contains a row-by-row breakdown plus summary counts.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmployeeImportResultDTO {

    private int totalRows;
    private int validRows;
    private int failedRows;

    /** Token used to confirm the import. Only present when validRows > 0. */
    private String confirmationToken;

    private List<EmployeeImportRowDTO> rows;

    /** Human-readable summary message */
    private String message;
}
