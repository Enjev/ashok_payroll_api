package com.jeevantech.payroll.service.master.impl;

import com.jeevantech.payroll.dto.master.TravelDeductionDTO;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.entity.master.MasterTravelDeduction;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import com.jeevantech.payroll.repository.master.MasterTravelDeductionRepository;
import com.jeevantech.payroll.repository.master.MasterVariableRepository;
import com.jeevantech.payroll.service.master.TravelDeductionService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class TravelDeductionServiceImpl implements TravelDeductionService {

    private final MasterTravelDeductionRepository repository;
    private final MasterSalaryCategoryRepository categoryRepository;
    private final MasterVariableRepository variableRepository;

    @Override
    @Transactional
    public TravelDeductionDTO createTravelDeduction(TravelDeductionDTO dto) {
        validateKmRange(dto);

        MasterSalaryCategory category = categoryRepository.findById(dto.getSalaryCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Salary Category", "id", dto.getSalaryCategoryId()));

        MasterVariable variable = variableRepository.findById(dto.getVariableId())
                .orElseThrow(() -> new ResourceNotFoundException("Variable", "id", dto.getVariableId()));

        MasterTravelDeduction entity = MasterTravelDeduction.builder()
                .salaryCategory(category)
                .variableType(dto.getVariableType() != null ? dto.getVariableType() : 2) // Default 2: Deduction
                .variable(variable)
                .accommodationProvided(dto.getAccommodationProvided() != null ? dto.getAccommodationProvided() : 0)
                .deductionAmountPerDay(dto.getDeductionAmountPerDay())
                .kmRangeFrom(dto.getKmRangeFrom())
                .kmRangeTo(dto.getKmRangeTo())
                .distanceType(dto.getDistanceType())
                .status(dto.getStatus() != null ? dto.getStatus() : 1)
                .build();
        entity = repository.save(entity);
        return mapToDTO(entity);
    }

    @Override
    @Transactional
    public TravelDeductionDTO updateTravelDeduction(Integer id, TravelDeductionDTO dto) {
        validateKmRange(dto);

        MasterTravelDeduction entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Travel deduction rule", "id", id));

        MasterSalaryCategory category = categoryRepository.findById(dto.getSalaryCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Salary Category", "id", dto.getSalaryCategoryId()));

        MasterVariable variable = variableRepository.findById(dto.getVariableId())
                .orElseThrow(() -> new ResourceNotFoundException("Variable", "id", dto.getVariableId()));

        entity.setSalaryCategory(category);
        entity.setVariableType(dto.getVariableType() != null ? dto.getVariableType() : 2);
        entity.setVariable(variable);
        entity.setAccommodationProvided(dto.getAccommodationProvided() != null ? dto.getAccommodationProvided() : 0);
        entity.setDeductionAmountPerDay(dto.getDeductionAmountPerDay());
        entity.setKmRangeFrom(dto.getKmRangeFrom());
        entity.setKmRangeTo(dto.getKmRangeTo());
        entity.setDistanceType(dto.getDistanceType());
        entity.setStatus(dto.getStatus() != null ? dto.getStatus() : 1);

        entity = repository.save(entity);
        return mapToDTO(entity);
    }

    private void validateKmRange(TravelDeductionDTO dto) {
        if (dto.getKmRangeFrom() != null && dto.getKmRangeTo() != null
                && dto.getKmRangeFrom().compareTo(dto.getKmRangeTo()) >= 0) {
            throw new ValidationException("KM Range 'From' value must be strictly less than 'To' value");
        }
    }

    @Override
    public TravelDeductionDTO getTravelDeductionById(Integer id) {
        MasterTravelDeduction entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Travel deduction rule", "id", id));
        return mapToDTO(entity);
    }

    @Override
    public Page<TravelDeductionDTO> searchTravelDeductions(String searchTerm, Integer categoryId, Pageable pageable) {
        Page<MasterTravelDeduction> page = repository.searchByTerm(searchTerm, categoryId, pageable);
        return page.map(this::mapToDTO);
    }

    @Override
    @Transactional
    public void deleteTravelDeduction(Integer id) {
        repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Travel deduction rule", "id", id));
        repository.deleteById(id);
    }

    private TravelDeductionDTO mapToDTO(MasterTravelDeduction entity) {
        return TravelDeductionDTO.builder()
                .id(entity.getId())
                .salaryCategoryId(entity.getSalaryCategory() != null ? entity.getSalaryCategory().getId() : null)
                .salaryCategoryName(entity.getSalaryCategory() != null ? entity.getSalaryCategory().getCategoryName() : null)
                .variableType(entity.getVariableType())
                .variableId(entity.getVariable() != null ? entity.getVariable().getId() : null)
                .variableName(entity.getVariable() != null ? entity.getVariable().getVariableName() : null)
                .accommodationProvided(entity.getAccommodationProvided())
                .deductionAmountPerDay(entity.getDeductionAmountPerDay())
                .kmRangeFrom(entity.getKmRangeFrom())
                .kmRangeTo(entity.getKmRangeTo())
                .distanceType(entity.getDistanceType())
                .status(entity.getStatus())
                .build();
    }
}