package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.leave.EarnedLeaveFilterRequest;
import com.jeevantech.payroll.dto.request.leave.EarnedLeavePayoutRequest;
import com.jeevantech.payroll.dto.request.leave.UpdateEarnedLeaveRequest;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.leave.EarnedLeaveHistoryResponse;
import com.jeevantech.payroll.dto.response.leave.EarnedLeaveSummaryResponse;

import java.util.List;

public interface EarnedLeaveService {
    PagedResponse<EarnedLeaveSummaryResponse> getPagedEarnedLeaves(EarnedLeaveFilterRequest request);
    int syncOrCalculateEarnedLeaves(Integer year);
    EarnedLeaveHistoryResponse getEarnedLeaveHistory(String empNo, Integer year);
    EarnedLeaveSummaryResponse updateEarnedLeave(Long id, UpdateEarnedLeaveRequest request);
    List<EarnedLeaveSummaryResponse> calculatePayout(EarnedLeavePayoutRequest request);
    int resetPayout(EarnedLeavePayoutRequest request);
}
