package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Totals for the leave report across ALL rows matching the filters (not just the loaded page)")
public class LeaveReportSummaryResponse {
    private long total;
    private long pending;
    private long approved;
    private long rejected;
    @Schema(description = "Approved requests whose period covers today")
    private long onLeaveToday;
    @Schema(description = "Request count per status (PENDING, APPROVED, REJECTED, ...)")
    private Map<String, Long> byStatus;
    @Schema(description = "Request count per leave type name")
    private Map<String, Long> byLeaveType;
    @Schema(description = "Request count per department name (requests whose employee has no department are omitted)")
    private Map<String, Long> byDepartment;
}
