package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.master.RateMultiplierDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface RateMultiplierService {
    RateMultiplierDTO createRateMultiplier(RateMultiplierDTO dto);
    RateMultiplierDTO updateRateMultiplier(Integer id, RateMultiplierDTO dto);
    RateMultiplierDTO getRateMultiplierById(Integer id);
    Page<RateMultiplierDTO> searchRateMultipliers(String searchTerm, Integer categoryId, String entity, Pageable pageable);
    void deleteRateMultiplier(Integer id);
}
