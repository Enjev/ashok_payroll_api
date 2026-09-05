package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.master.TravelDeductionDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface TravelDeductionService {
    TravelDeductionDTO createTravelDeduction(TravelDeductionDTO dto);
    TravelDeductionDTO updateTravelDeduction(Integer id, TravelDeductionDTO dto);
    TravelDeductionDTO getTravelDeductionById(Integer id);
    Page<TravelDeductionDTO> searchTravelDeductions(String searchTerm, Integer categoryId, Pageable pageable);
    void deleteTravelDeduction(Integer id);
}
