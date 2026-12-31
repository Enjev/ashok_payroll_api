package com.jeevantech.payroll.service.master.impl;

import com.jeevantech.payroll.dto.request.master.WorkGradeRequest;
import com.jeevantech.payroll.dto.response.master.WorkGradeResponse;
import com.jeevantech.payroll.entity.master.MasterJobDetail;
import com.jeevantech.payroll.entity.master.MasterWorkCapacity;
import com.jeevantech.payroll.entity.master.MasterWorkGrade;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.mapper.master.MasterDataMapper;
import com.jeevantech.payroll.repository.master.MasterJobDetailRepository;
import com.jeevantech.payroll.repository.master.MasterWorkCapacityRepository;
import com.jeevantech.payroll.repository.master.MasterWorkGradeRepository;
import com.jeevantech.payroll.service.master.MasterWorkGradeService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MasterWorkGradeServiceImpl implements MasterWorkGradeService {

    private final MasterWorkGradeRepository repository;
    private final MasterWorkCapacityRepository workCapacityRepository;
    private final MasterJobDetailRepository jobDetailRepository;
    private final MasterDataMapper mapper;

    @Override
    @Transactional
    public WorkGradeResponse createWorkGrade(WorkGradeRequest request) {
        if (request.getGrade() != null && repository.existsByGradeIgnoreCase(request.getGrade().trim())) {
            throw new DuplicateResourceException("Value already exists");
        }
        MasterWorkGrade entity = mapper.toWorkGradeEntity(request);
        applyRelations(entity, request);
        repository.save(entity);
        return mapToResponse(entity);
    }

    @Override
    @Transactional
    public WorkGradeResponse updateWorkGrade(Integer id, WorkGradeRequest request) {
        MasterWorkGrade entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Work Grade not found with id: " + id));
        if (request.getGrade() != null && repository.existsByGradeIgnoreCaseAndWorkGradeIdNot(request.getGrade().trim(), id)) {
            throw new DuplicateResourceException("Value already exists");
        }
        mapper.updateWorkGradeFromRequest(request, entity);
        applyRelations(entity, request);
        repository.save(entity);
        return mapToResponse(entity);
    }

    @Override
    public WorkGradeResponse getWorkGradeById(Integer id) {
        MasterWorkGrade entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Work Grade not found with id: " + id));
        return mapToResponse(entity);
    }

    @Override
    @Transactional
    public void deleteWorkGrade(Integer id) {
        if (!repository.existsById(id)) {
            throw new ResourceNotFoundException("Work Grade not found with id: " + id);
        }
        repository.deleteById(id);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<WorkGradeResponse> searchWorkGrades(String searchTerm, Pageable pageable) {
        Page<MasterWorkGrade> page;
        if (searchTerm != null && !searchTerm.trim().isEmpty()) {
            page = repository.search(searchTerm, pageable);
        } else {
            page = repository.findAll(pageable);
        }
        return page.map(this::mapToResponse);
    }

    @Override
    public List<WorkGradeResponse> getActiveWorkGrades() {
        return repository.findByIsActive(1).stream().map(this::mapToResponse).toList();
    }

    // ==================== Private Helpers ====================

    /**
     * Resolves work capacity and job detail IDs from the request into
     * proper JPA entities and sets them on the entity's @ManyToMany collections.
     */
    private void applyRelations(MasterWorkGrade entity, WorkGradeRequest request) {
        // Work Capacities
        if (request.getWorkCapacityId() != null && !request.getWorkCapacityId().isEmpty()) {
            List<Integer> capacityIds = request.getWorkCapacityId().stream()
                    .map(Long::intValue).collect(Collectors.toList());
            Set<MasterWorkCapacity> capacities = new HashSet<>(workCapacityRepository.findAllById(capacityIds));
            if (capacities.size() != new HashSet<>(capacityIds).size()) {
                throw new ValidationException("One or more selected work capacities do not exist");
            }
            entity.setWorkCapacities(capacities);
        } else {
            entity.setWorkCapacities(new HashSet<>());
        }

        // Job Details
        if (request.getJobDetailId() != null && !request.getJobDetailId().isEmpty()) {
            List<Integer> jobDetailIds = request.getJobDetailId().stream()
                    .map(Long::intValue).collect(Collectors.toList());
            Set<MasterJobDetail> jobDetails = new HashSet<>(jobDetailRepository.findAllById(jobDetailIds));
            if (jobDetails.size() != new HashSet<>(jobDetailIds).size()) {
                throw new ValidationException("One or more selected job details do not exist");
            }
            entity.setJobDetails(jobDetails);
        } else {
            entity.setJobDetails(new HashSet<>());
        }
    }

    /**
     * Maps a MasterWorkGrade entity to WorkGradeResponse, populating:
     * - workCapacityId list from the loaded @ManyToMany collection
     * - jobDetailId list from the loaded @ManyToMany collection
     * - workCapacityName as a comma-joined string for display
     * - jobDetailName as a comma-joined string for display
     */
    private WorkGradeResponse mapToResponse(MasterWorkGrade entity) {
        WorkGradeResponse response = mapper.toWorkGradeResponse(entity);

        // Populate IDs from entity collections
        if (entity.getWorkCapacities() != null && !entity.getWorkCapacities().isEmpty()) {
            response.setWorkCapacityId(
                entity.getWorkCapacities().stream()
                    .map(wc -> wc.getCapacityId().longValue())
                    .collect(Collectors.toList())
            );
            response.setWorkCapacityName(
                entity.getWorkCapacities().stream()
                    .map(MasterWorkCapacity::getCapacityName)
                    .collect(Collectors.joining(", "))
            );
        } else {
            response.setWorkCapacityId(Collections.emptyList());
        }

        if (entity.getJobDetails() != null && !entity.getJobDetails().isEmpty()) {
            response.setJobDetailId(
                entity.getJobDetails().stream()
                    .map(jd -> jd.getJobDetailId().longValue())
                    .collect(Collectors.toList())
            );
            response.setJobDetailName(
                entity.getJobDetails().stream()
                    .map(MasterJobDetail::getJobDetailName)
                    .collect(Collectors.joining(", "))
            );
        } else {
            response.setJobDetailId(Collections.emptyList());
        }

        return response;
    }
}
