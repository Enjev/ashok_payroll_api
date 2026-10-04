package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.salary.distribution.PaymentDistributionFilterRequest;
import com.jeevantech.payroll.dto.salary.distribution.PaymentDistributionItemDTO;
import com.jeevantech.payroll.dto.salary.distribution.PaymentDistributionSaveRequest;
import com.jeevantech.payroll.dto.salary.distribution.PaymentDistributionStatusUpdateRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface PaymentDistributionService {

    List<String> getAvailablePeriods(String earningsType);

    PagedResponse<PaymentDistributionItemDTO> getPendingCandidates(PaymentDistributionFilterRequest filter);

    int saveDistribution(PaymentDistributionSaveRequest request, String currentUser);

    PagedResponse<PaymentDistributionItemDTO> getHistory(PaymentDistributionFilterRequest filter, Pageable pageable);

    int updateDistributionStatus(PaymentDistributionStatusUpdateRequest request, String currentUser);

    boolean deleteDistribution(Long id, String currentUser);

    int deleteBulkDistribution(List<Long> ids, String currentUser);
}