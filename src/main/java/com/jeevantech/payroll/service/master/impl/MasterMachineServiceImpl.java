package com.jeevantech.payroll.service.master.impl;

import com.jeevantech.payroll.dto.request.master.MachineRequest;
import com.jeevantech.payroll.dto.response.master.MachineResponse;
import com.jeevantech.payroll.entity.master.MasterMachine;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.mapper.master.MasterDataMapper;
import com.jeevantech.payroll.repository.master.MasterMachineRepository;
import com.jeevantech.payroll.service.master.MasterMachineService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MasterMachineServiceImpl implements MasterMachineService {

    private final MasterMachineRepository repository;
    private final MasterDataMapper mapper;

    @Override
    @Transactional
    public MachineResponse createMachine(MachineRequest request) {
        if (request.getMachineName() != null && repository.existsByMachineNameIgnoreCase(request.getMachineName().trim())) {
            throw new DuplicateResourceException("Value already exists");
        }
        MasterMachine entity = mapper.toMachineEntity(request);
        if (entity.getIsActive() == null) {
            entity.setIsActive(1);
        }
        MasterMachine saved = repository.save(entity);
        return mapper.toMachineResponse(saved);
    }

    @Override
    @Transactional
    public MachineResponse updateMachine(Integer id, MachineRequest request) {
        MasterMachine entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Machine not found with id: " + id));
        
        if (request.getMachineName() != null && repository.existsByMachineNameIgnoreCaseAndMachineIdNot(request.getMachineName().trim(), id)) {
            throw new DuplicateResourceException("Value already exists");
        }

        mapper.updateMachineFromRequest(request, entity);
        MasterMachine saved = repository.save(entity);
        return mapper.toMachineResponse(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public MachineResponse getMachineById(Integer id) {
        return repository.findById(id)
                .map(mapper::toMachineResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Machine not found with id: " + id));
    }

    @Override
    @Transactional
    public void deleteMachine(Integer id) {
        if (!repository.existsById(id)) {
            throw new ResourceNotFoundException("Machine not found with id: " + id);
        }
        repository.deleteById(id);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<MachineResponse> searchMachines(String search, Pageable pageable) {
        Page<MasterMachine> entities;
        if (StringUtils.hasText(search)) {
            entities = repository.search(search.trim(), pageable);
        } else {
            entities = repository.findAll(pageable);
        }
        return entities.map(mapper::toMachineResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MachineResponse> getActiveMachines() {
        return mapper.toMachineResponseList(repository.findByIsActive(1));
    }
}
