package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Every overtime row matching the report filters, for Excel/PDF export")
public class OvertimeReportExportResponse {
    private List<OvertimeResponse> rows;
    @Schema(description = "Number of rows that match the filters")
    private long totalElements;
    @Schema(description = "True when the safety limit was hit and rows is shorter than totalElements")
    private boolean truncated;
    @Schema(description = "Safety limit applied to a single export")
    private int limit;
}
