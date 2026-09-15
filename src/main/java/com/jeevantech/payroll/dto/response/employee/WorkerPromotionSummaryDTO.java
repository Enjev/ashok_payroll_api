package com.jeevantech.payroll.dto.response.employee;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class WorkerPromotionSummaryDTO {
    private long totalRequests;
    private long pendingApprovals;
    private long approved;
    private long rejected;
}
