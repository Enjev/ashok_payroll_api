package com.jeevantech.payroll.service.master.impl;

import com.jeevantech.payroll.dto.master.RateMultiplierDTO;
import com.jeevantech.payroll.entity.master.MasterRateMultiplier;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.master.MasterRateMultiplierRepository;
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

    @Override
    @Transactional
    public RateMultiplierDTO createRateMultiplier(RateMultiplierDTO dto) {
        MasterRateMultiplier entity = MasterRateMultiplier.builder()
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
        MasterRateMultiplier entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Rate multiplier", "id", id));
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
    public Page<RateMultiplierDTO> searchRateMultipliers(String searchTerm, Pageable pageable) {
        Page<MasterRateMultiplier> page = repository.searchByTerm(searchTerm, pageable);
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
                .salaryCategory(entity.getSalaryCategory())
                .multiplier(entity.getMultiplier())
                .status(entity.getStatus())
                .build();
    }
}
