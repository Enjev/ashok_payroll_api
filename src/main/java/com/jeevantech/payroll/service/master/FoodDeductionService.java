package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.master.FoodDeductionDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface FoodDeductionService {
    FoodDeductionDTO createFoodDeduction(FoodDeductionDTO dto);
    FoodDeductionDTO updateFoodDeduction(Integer id, FoodDeductionDTO dto);
    FoodDeductionDTO getFoodDeductionById(Integer id);
    Page<FoodDeductionDTO> searchFoodDeductions(String searchTerm, Integer categoryId, Pageable pageable);
    void deleteFoodDeduction(Integer id);
}
