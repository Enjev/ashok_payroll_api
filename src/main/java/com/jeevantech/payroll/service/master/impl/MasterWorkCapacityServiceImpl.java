package com.jeevantech.payroll.service.master.impl;

import com.jeevantech.payroll.dto.master.MasterWorkCapacityDto;
import com.jeevantech.payroll.entity.master.MasterWorkCapacity;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.master.MasterWorkCapacityRepository;
import com.jeevantech.payroll.service.master.MasterWorkCapacityService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MasterWorkCapacityServiceImpl implements MasterWorkCapacityService {

    private final MasterWorkCapacityRepository repository;

    @Override
    @Transactional
    public MasterWorkCapacityDto createWorkCapacity(MasterWorkCapacityDto dto) {
        if (repository.findByCapacityNameIgnoreCase(dto.getCapacityName()).isPresent()) {
            throw new com.jeevantech.payroll.exception.DuplicateResourceException("Work Capacity name already exists");
        }

        MasterWorkCapacity entity = new MasterWorkCapacity();
        entity.setCapacityName(dto.getCapacityName());
        entity.setDescription(dto.getDescription());
        entity.setIsActive(dto.getIsActive() != null ? dto.getIsActive() : 1);
        entity.setMachineCount(dto.getMachineCount() != null ? dto.getMachineCount() : 0);

        MasterWorkCapacity saved = repository.save(entity);
        return mapToDto(saved);
    }

    @Override
    @Transactional
    public MasterWorkCapacityDto updateWorkCapacity(Integer capacityId, MasterWorkCapacityDto dto) {
        MasterWorkCapacity entity = repository.findById(capacityId)
                .orElseThrow(() -> new ResourceNotFoundException("Work Capacity not found with id: " + capacityId));

        repository.findByCapacityNameIgnoreCase(dto.getCapacityName())
                .filter(existing -> !existing.getCapacityId().equals(capacityId))
                .ifPresent(existing -> {
                    throw new com.jeevantech.payroll.exception.DuplicateResourceException("Work Capacity name already exists");
                });

        entity.setCapacityName(dto.getCapacityName());
        entity.setDescription(dto.getDescription());
        if (dto.getIsActive() != null) {
            entity.setIsActive(dto.getIsActive());
        }
        if (dto.getMachineCount() != null) {
            entity.setMachineCount(dto.getMachineCount());
        }

        MasterWorkCapacity updated = repository.save(entity);
        return mapToDto(updated);
    }

    @Override
    @Transactional(readOnly = true)
    public MasterWorkCapacityDto getWorkCapacityById(Integer capacityId) {
        MasterWorkCapacity entity = repository.findById(capacityId)
                .orElseThrow(() -> new ResourceNotFoundException("Work Capacity not found with id: " + capacityId));
        return mapToDto(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<MasterWorkCapacityDto> searchWorkCapacity(String search, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "capacityName"));
        Page<MasterWorkCapacity> entityPage = repository.searchWorkCapacity(search, pageable);
        return entityPage.map(this::mapToDto);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MasterWorkCapacityDto> getAllActiveWorkCapacities() {
        return repository.findAll().stream()
                .filter(entity -> entity.getIsActive() == 1)
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    private MasterWorkCapacityDto mapToDto(MasterWorkCapacity entity) {
        return MasterWorkCapacityDto.builder()
                .capacityId(entity.getCapacityId())
                .capacityName(entity.getCapacityName())
                .description(entity.getDescription())
                .isActive(entity.getIsActive())
                .machineCount(entity.getMachineCount())
                .createdAt(entity.getCreatedDateTime())
                .updatedAt(entity.getUpdatedDateTime())
                .createdBy(entity.getCreatedBy())
                .updatedBy(entity.getUpdatedBy())
                .build();
    }
}
