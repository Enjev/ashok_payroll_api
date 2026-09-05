package com.jeevantech.payroll.dto.response.leave;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EarnedLeaveHistoryResponse {
    private EarnedLeaveSummaryResponse summary;
    private List<EarnedLeaveMonthDetailDTO> monthlyDetails;
}
