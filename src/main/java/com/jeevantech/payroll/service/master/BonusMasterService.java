package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.master.bonus.BonusMasterRequest;
import com.jeevantech.payroll.dto.master.bonus.BonusMasterResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import org.springframework.data.domain.Pageable;

public interface BonusMasterService {

    BonusMasterResponse createBonusMaster(BonusMasterRequest request);

    BonusMasterResponse updateBonusMaster(Long id, BonusMasterRequest request);

    BonusMasterResponse getBonusMasterById(Long id);

    void deleteBonusMaster(Long id);

    PagedResponse<BonusMasterResponse> getPagedBonusMasters(String searchTerm, Integer branchId, Integer salaryCategoryId, Pageable pageable);
}