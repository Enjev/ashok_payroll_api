package com.jeevantech.payroll.service.master.impl;

import com.jeevantech.payroll.dto.master.RateMultiplierDTO;
import com.jeevantech.payroll.entity.master.MasterRateMultiplier;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.master.MasterRateMultiplierRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import com.jeevantech.payroll.service.master.RateMultiplierService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class RateMultiplierServiceImpl implements RateMultiplierService {

    private final MasterRateMultiplierRepository repository;
    private final MasterSalaryCategoryRepository salaryCategoryRepository;

    private void checkForDuplicates(RateMultiplierDTO dto, Integer excludeId) {
        if (dto.getStatus() != null && dto.getStatus() == 1) {
            java.util.List<MasterRateMultiplier> existing = dto.getSalaryCategoryId() != null
                ? repository.findBySalaryCategoryAndMasterSalaryCategory_IdAndStatus(dto.getSalaryCategory(), dto.getSalaryCategoryId(), 1)
                : repository.findBySalaryCategoryAndStatus(dto.getSalaryCategory(), 1);
            if (existing.stream().anyMatch(e -> !e.getId().equals(excludeId))) {
                throw new com.jeevantech.payroll.exception.ValidationException("An active rate multiplier already exists for this type/category.");
            }
        }
    }

    @Override
    @Transactional
    public RateMultiplierDTO createRateMultiplier(RateMultiplierDTO dto) {
        validateAndClean(dto);
        checkForDuplicates(dto, null);
        MasterSalaryCategory category = null;
        if (dto.getSalaryCategoryId() != null) {
            category = salaryCategoryRepository.findById(dto.getSalaryCategoryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Salary category", "id", dto.getSalaryCategoryId()));
        }
        
        MasterRateMultiplier entity = MasterRateMultiplier.builder()
                .masterSalaryCategory(category)
                .salaryCategory(dto.getSalaryCategory())
                .multiplier(dto.getMultiplier())
                .status(dto.getStatus())
                .build();
        entity = repository.save(entity);
        return mapToDTO(entity);
    }

    @Override
    @Transactional
    public RateMultiplierDTO updateRateMultiplier(Integer id, RateMultiplierDTO dto) {
        validateAndClean(dto);
        checkForDuplicates(dto, id);
        MasterRateMultiplier entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Rate multiplier", "id", id));
                
        MasterSalaryCategory category = null;
        if (dto.getSalaryCategoryId() != null) {
            category = salaryCategoryRepository.findById(dto.getSalaryCategoryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Salary category", "id", dto.getSalaryCategoryId()));
        }
        entity.setMasterSalaryCategory(category);
        entity.setSalaryCategory(dto.getSalaryCategory());
        entity.setMultiplier(dto.getMultiplier());
        entity.setStatus(dto.getStatus());
        entity = repository.save(entity);
        return mapToDTO(entity);
    }

    @Override
    public RateMultiplierDTO getRateMultiplierById(Integer id) {
        // H3 fix
        MasterRateMultiplier entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Rate multiplier", "id", id));
        return mapToDTO(entity);
    }

    @Override
    public Page<RateMultiplierDTO> searchRateMultipliers(String searchTerm, Integer categoryId, String entity, Pageable pageable) {
        Page<MasterRateMultiplier> page = repository.searchByFilters(searchTerm, categoryId, entity, pageable);
        return page.map(this::mapToDTO);
    }

    @Override
    @Transactional
    public void deleteRateMultiplier(Integer id) {
        // H4 fix: verify existence first so callers get 404 rather than an uncaught 500
        repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Rate multiplier", "id", id));
        repository.deleteById(id);
    }

    private RateMultiplierDTO mapToDTO(MasterRateMultiplier entity) {
        return RateMultiplierDTO.builder()
                .id(entity.getId())
                .salaryCategoryId(entity.getMasterSalaryCategory() != null ? entity.getMasterSalaryCategory().getId() : null)
                .salaryCategoryName(entity.getMasterSalaryCategory() != null ? entity.getMasterSalaryCategory().getCategoryName() : null)
                .salaryCategory(entity.getSalaryCategory())
                .multiplier(entity.getMultiplier())
                .status(entity.getStatus())
                .build();
    }


    private void validateAndClean(RateMultiplierDTO dto) {
        if (dto.getSalaryCategory() == null || dto.getSalaryCategory().isBlank()) {
            throw new com.jeevantech.payroll.exception.ValidationException("Multiplier type is required");
        }
        String cat = dto.getSalaryCategory().trim();
        cat = cat.substring(0, 1).toUpperCase() + cat.substring(1).toLowerCase();
        if (!"Holiday".equals(cat) && !"Overtime".equals(cat)) {
            throw new com.jeevantech.payroll.exception.ValidationException("Multiplier type must be Holiday or Overtime");
        }
        dto.setSalaryCategory(cat);

        if (dto.getMultiplier() == null || dto.getMultiplier().isBlank()) {
            throw new com.jeevantech.payroll.exception.ValidationException("Multiplier value is required");
        }
        String mult = dto.getMultiplier().trim();
        if (!mult.matches("^\\d+(\\.\\d+)?x?$")) {
            throw new com.jeevantech.payroll.exception.ValidationException("Multiplier must be a positive number, e.g. 1.5 or 1.5x");
        }
        dto.setMultiplier(mult);
    }
}

