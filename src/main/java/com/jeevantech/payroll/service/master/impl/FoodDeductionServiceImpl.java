package com.jeevantech.payroll.service.master.impl;

import com.jeevantech.payroll.dto.master.FoodDeductionDTO;
import com.jeevantech.payroll.entity.master.MasterFoodDeduction;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.master.MasterFoodDeductionRepository;
import com.jeevantech.payroll.service.master.FoodDeductionService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class FoodDeductionServiceImpl implements FoodDeductionService {

    private final MasterFoodDeductionRepository repository;

    @Override
    @Transactional
    public FoodDeductionDTO createFoodDeduction(FoodDeductionDTO dto) {
        MasterFoodDeduction entity = MasterFoodDeduction.builder()
                .ruleName(dto.getRuleName())
                .salaryCategory(dto.getSalaryCategory())
                .accommodationProvided(dto.getAccommodationProvided())
                .deductionAmountPerDay(dto.getDeductionAmountPerDay())
                .deductOnLeave(dto.getDeductOnLeave())
                .deductOnAbsent(dto.getDeductOnAbsent())
                .status(dto.getStatus())
                .build();
        entity = repository.save(entity);
        return mapToDTO(entity);
    }

    @Override
    @Transactional
    public FoodDeductionDTO updateFoodDeduction(Integer id, FoodDeductionDTO dto) {
        // H3 fix: use ResourceNotFoundException (→ HTTP 404) instead of RuntimeException (→ HTTP 500)
        MasterFoodDeduction entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Food deduction rule", "id", id));

        entity.setRuleName(dto.getRuleName());
        entity.setSalaryCategory(dto.getSalaryCategory());
        entity.setAccommodationProvided(dto.getAccommodationProvided());
        entity.setDeductionAmountPerDay(dto.getDeductionAmountPerDay());
        entity.setDeductOnLeave(dto.getDeductOnLeave());
        entity.setDeductOnAbsent(dto.getDeductOnAbsent());
        entity.setStatus(dto.getStatus());

        entity = repository.save(entity);
        return mapToDTO(entity);
    }

    @Override
    public FoodDeductionDTO getFoodDeductionById(Integer id) {
        // H3 fix
        MasterFoodDeduction entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Food deduction rule", "id", id));
        return mapToDTO(entity);
    }

    @Override
    public Page<FoodDeductionDTO> searchFoodDeductions(String searchTerm, Pageable pageable) {
        Page<MasterFoodDeduction> page = repository.searchByTerm(searchTerm, pageable);
        return page.map(this::mapToDTO);
    }

    @Override
    @Transactional
    public void deleteFoodDeduction(Integer id) {
        // H4 fix: verify existence first so callers get 404 rather than an uncaught 500
        repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Food deduction rule", "id", id));
        repository.deleteById(id);
    }

    private FoodDeductionDTO mapToDTO(MasterFoodDeduction entity) {
        return FoodDeductionDTO.builder()
                .id(entity.getId())
                .ruleName(entity.getRuleName())
                .salaryCategory(entity.getSalaryCategory())
                .accommodationProvided(entity.getAccommodationProvided())
                .deductionAmountPerDay(entity.getDeductionAmountPerDay())
                .deductOnLeave(entity.getDeductOnLeave())
                .deductOnAbsent(entity.getDeductOnAbsent())
                .status(entity.getStatus())
                .build();
    }
}
