package com.jeevantech.payroll.service.master.impl;

import com.jeevantech.payroll.dto.request.master.TaskRequest;
import com.jeevantech.payroll.dto.response.master.TaskResponse;
import com.jeevantech.payroll.entity.master.MasterTask;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.mapper.master.MasterDataMapper;
import com.jeevantech.payroll.repository.master.MasterTaskRepository;
import com.jeevantech.payroll.service.master.MasterTaskService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MasterTaskServiceImpl implements MasterTaskService {

    private final MasterTaskRepository repository;
    private final MasterDataMapper mapper;

    @Override
    @Transactional
    public TaskResponse createTask(TaskRequest request) {
        validate(request);
        if (repository.existsByTaskNameIgnoreCase(request.getTaskName().trim())) {
            throw new DuplicateResourceException("Task already exists");
        }
        MasterTask entity = mapper.toTaskEntity(request);
        entity.setTaskName(entity.getTaskName().trim());
        if (entity.getIsActive() == null) {
            entity.setIsActive(1);
        }
        return mapper.toTaskResponse(repository.save(entity));
    }

    @Override
    @Transactional
    public TaskResponse updateTask(Integer id, TaskRequest request) {
        validate(request);
        MasterTask entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with id: " + id));
        if (repository.existsByTaskNameIgnoreCaseAndTaskIdNot(request.getTaskName().trim(), id)) {
            throw new DuplicateResourceException("Task already exists");
        }
        mapper.updateTaskFromRequest(request, entity);
        entity.setTaskName(entity.getTaskName().trim());
        return mapper.toTaskResponse(repository.save(entity));
    }

    @Override
    @Transactional(readOnly = true)
    public TaskResponse getTaskById(Integer id) {
        return repository.findById(id)
                .map(mapper::toTaskResponse)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found with id: " + id));
    }

    @Override
    @Transactional
    public void deleteTask(Integer id) {
        if (!repository.existsById(id)) {
            throw new ResourceNotFoundException("Task not found with id: " + id);
        }
        try {
            repository.deleteById(id);
            repository.flush();
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            throw new ValidationException("Task is used in task assignments; mark it inactive instead of deleting.");
        }
    }

    @Override
    @Transactional(readOnly = true)
    public Page<TaskResponse> searchTasks(String search, Long divisionId, Long departmentId, Pageable pageable) {
        Page<MasterTask> entities = repository.search(
                StringUtils.hasText(search) ? search.trim() : null, divisionId, departmentId, pageable);
        return entities.map(mapper::toTaskResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TaskResponse> getActiveTasks() {
        return mapper.toTaskResponseList(repository.findByIsActiveOrderByTaskNameAsc(1));
    }

    private void validate(TaskRequest request) {
        if (request.getMaxPersons() < request.getMinPersons()) {
            throw new ValidationException("Maximum persons cannot be less than minimum persons");
        }
    }
}
