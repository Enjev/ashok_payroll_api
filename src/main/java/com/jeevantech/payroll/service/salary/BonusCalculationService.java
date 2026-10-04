package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.salary.bonus.*;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface BonusCalculationService {

    PagedResponse<BonusCalculationResponse> getBonusList(
            Integer companyId,
            Integer calculationYear,
            Integer branchId,
Integer divisionId,
Integer departmentId,
Integer designationId,
            Integer salaryCategoryId,
            String gender,
            Integer accommodationId,
            String searchTerm,
            String status,
            Pageable pageable);

    BonusCalculationDetailResponse getBonusDetail(Long id);

    int calculateOrSyncBonus(BonusCalculationRequest request);

    BonusCalculationDetailResponse updateOpeningSalary(Long id, UpdateOpeningSalaryRequest request);

    BonusCalculationResponse updateStatus(Long id, UpdateBonusStatusRequest request);

    List<BonusCalculationResponse> calculatePayout(BonusPayoutRequest request);

    List<BonusCalculationResponse> resetPayout(BonusPayoutRequest request);

    CompanyBonusConfigResponse getCompanyBonusConfig(Integer companyId, Integer year);
}