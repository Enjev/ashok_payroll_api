package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Totals for the overtime report across ALL rows matching the filters (not just the loaded page)")
public class OvertimeReportSummaryResponse {
    private long total;
    private long pending;
    private long approved;
    private long rejected;
    @Schema(description = "Hours of PENDING requests")
    private BigDecimal pendingHours;
    @Schema(description = "Hours of APPROVED requests")
    private BigDecimal approvedHours;
    @Schema(description = "Hours of all requests")
    private BigDecimal totalHours;
}
