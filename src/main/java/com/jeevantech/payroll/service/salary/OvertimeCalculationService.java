package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.salary.overtime.*;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.List;

public interface OvertimeCalculationService {

    PagedResponse<OvertimeCalculationResponse> getOvertimeList(
            Integer companyId,
            Integer calculationYear,
            Integer calculationMonth,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer designationId,
            Integer salaryCategoryId,
            String gender,
            Integer accommodationId,
            String searchTerm,
            String status,
            BigDecimal minOvertimeHours,
            Pageable pageable);

    int calculateOrSyncOvertime(OvertimeCalculationRequest request);

    /** Puts the employees deleted from this month's list back on it. */
    void restoreRemoved(Integer companyId, Integer year, Integer month);

    List<OvertimeCalculationResponse> calculateSelectedPayout(OvertimePayoutRequest request);

    List<OvertimeCalculationResponse> saveCalculatedOvertime(OvertimeSaveRequest request);

    List<OvertimeCalculationResponse> resetPayout(OvertimePayoutRequest request);

    OvertimeDaywiseDetailResponse getDaywiseOvertimeDetails(Long id);

    void deleteOvertimeCalculation(Long id);

    int deleteOvertimeCalculationsBatch(OvertimeDeleteRequest request);
}