package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Result of a bulk attendance import operation")
public class BulkImportResult {

    @Schema(description = "Total rows processed from the file")
    private int totalRows;

    @Schema(description = "Number of successfully imported punch records")
    private int successCount;

    @Schema(description = "Number of rows that failed to import")
    private int errorCount;

    @Schema(description = "Detailed error messages per row")
    @Builder.Default
    private List<String> errors = new ArrayList<>();

    @Schema(description = "Number of employees whose daily summary was reprocessed")
    private int reprocessedCount;

    public void addError(String error) {
        this.errors.add(error);
        this.errorCount = this.errors.size();
    }
}
