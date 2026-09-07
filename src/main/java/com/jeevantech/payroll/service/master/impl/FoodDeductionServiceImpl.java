package com.jeevantech.payroll.service.master.impl;

import com.jeevantech.payroll.dto.master.FoodDeductionDTO;
import com.jeevantech.payroll.entity.master.MasterFoodDeduction;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterFoodDeductionRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import com.jeevantech.payroll.repository.master.MasterVariableRepository;
import com.jeevantech.payroll.service.master.FoodDeductionService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class FoodDeductionServiceImpl implements FoodDeductionService {

    private final MasterFoodDeductionRepository repository;
    private final MasterSalaryCategoryRepository categoryRepository;
    private final MasterVariableRepository variableRepository;

    @Override
    @Transactional
    public FoodDeductionDTO createFoodDeduction(FoodDeductionDTO dto) {
        validateNoOverlap(null, dto.getSalaryCategoryId(), dto.getAccommodationProvided(), dto.getStatus());
        MasterSalaryCategory category = categoryRepository.findById(dto.getSalaryCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Salary Category", "id", dto.getSalaryCategoryId()));

        MasterVariable variable = variableRepository.findById(dto.getVariableId())
                .orElseThrow(() -> new ResourceNotFoundException("Variable", "id", dto.getVariableId()));

        MasterFoodDeduction entity = MasterFoodDeduction.builder()
                .salaryCategory(category)
                .variableType(dto.getVariableType() != null ? dto.getVariableType() : 2) // Default 2: Deduction
                .variable(variable)
                .accommodationProvided(dto.getAccommodationProvided())
                .deductionAmountPerDay(dto.getDeductionAmountPerDay())
                .deductOnPresent(dto.getDeductOnPresent() != null ? dto.getDeductOnPresent() : (dto.getDeductOnAbsent() != null && dto.getDeductOnAbsent() == 1 ? 0 : 1))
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

        validateNoOverlap(id, dto.getSalaryCategoryId(), dto.getAccommodationProvided(), dto.getStatus());

        MasterSalaryCategory category = categoryRepository.findById(dto.getSalaryCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Salary Category", "id", dto.getSalaryCategoryId()));

        MasterVariable variable = variableRepository.findById(dto.getVariableId())
                .orElseThrow(() -> new ResourceNotFoundException("Variable", "id", dto.getVariableId()));

        entity.setSalaryCategory(category);
        entity.setVariableType(dto.getVariableType() != null ? dto.getVariableType() : 2);
        entity.setVariable(variable);
        entity.setAccommodationProvided(dto.getAccommodationProvided());
        entity.setDeductionAmountPerDay(dto.getDeductionAmountPerDay());
        entity.setDeductOnPresent(dto.getDeductOnPresent() != null ? dto.getDeductOnPresent() : (dto.getDeductOnAbsent() != null && dto.getDeductOnAbsent() == 1 ? 0 : 1));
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
    public Page<FoodDeductionDTO> searchFoodDeductions(String searchTerm, Integer categoryId, Pageable pageable) {
        Page<MasterFoodDeduction> page = repository.searchByTerm(searchTerm, categoryId, pageable);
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
                .salaryCategoryId(entity.getSalaryCategory() != null ? entity.getSalaryCategory().getId() : null)
                .salaryCategoryName(entity.getSalaryCategory() != null ? entity.getSalaryCategory().getCategoryName() : null)
                .variableType(entity.getVariableType())
                .variableId(entity.getVariable() != null ? entity.getVariable().getId() : null)
                .variableName(entity.getVariable() != null ? entity.getVariable().getVariableName() : null)
                .accommodationProvided(entity.getAccommodationProvided())
                .deductionAmountPerDay(entity.getDeductionAmountPerDay())
                .deductOnPresent(entity.getDeductOnPresent())
                .deductOnAbsent(entity.getDeductOnAbsent())
                .status(entity.getStatus())
                .build();
    }

    private void validateNoOverlap(Integer id, Integer categoryId, Integer accommodationProvided, Integer status) {
        if (status == null || status != 1 || categoryId == null) {
            return;
        }
        List<MasterFoodDeduction> existing = repository.findBySalaryCategoryIdAndStatus(categoryId, 1);
        boolean duplicate = existing.stream().anyMatch(r ->
                (id == null || !r.getId().equals(id)) &&
                Objects.equals(r.getAccommodationProvided(), accommodationProvided));
        if (duplicate) {
            throw new ValidationException("An active food deduction rule already exists for this salary category and accommodation setting.");
        }
    }
}
