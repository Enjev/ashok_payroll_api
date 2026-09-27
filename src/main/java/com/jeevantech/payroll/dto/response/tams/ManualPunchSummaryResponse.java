package com.jeevantech.payroll.dto.response.tams;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class ManualPunchSummaryResponse {
    private long totalRequests;
    private long pendingApprovals;
    private long approved;
    private long rejected;
    private long cancelled;
}
