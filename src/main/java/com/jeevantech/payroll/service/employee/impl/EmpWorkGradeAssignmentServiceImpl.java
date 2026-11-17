package com.jeevantech.payroll.service.employee.impl;

import com.jeevantech.payroll.dto.request.employee.EmpWorkGradeAssignmentRequest;
import com.jeevantech.payroll.dto.response.employee.EmpWorkGradeAssignmentResponse;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.employee.EmpWorkGradeAssignment;
import com.jeevantech.payroll.entity.master.MasterWorkGrade;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.mapper.employee.EmpWorkGradeAssignmentMapper;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpWorkGradeAssignmentRepository;
import com.jeevantech.payroll.repository.master.MasterWorkGradeRepository;
import com.jeevantech.payroll.service.employee.EmpWorkGradeAssignmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.HashSet;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageImpl;

@Service
@RequiredArgsConstructor
public class EmpWorkGradeAssignmentServiceImpl implements EmpWorkGradeAssignmentService {

    private final EmpWorkGradeAssignmentRepository repository;
    private final EmpWorkGradeAssignmentMapper mapper;
    private final EmpMasterRepository empMasterRepository;
    private final MasterWorkGradeRepository masterWorkGradeRepository;

    @Override
    @Transactional
    public EmpWorkGradeAssignmentResponse assignGrade(EmpWorkGradeAssignmentRequest request) {
        EmpMaster employee = empMasterRepository.findById(request.getEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found with id: " + request.getEmpNo()));

        MasterWorkGrade workGrade = masterWorkGradeRepository.findById(request.getWorkGradeId())
                .orElseThrow(() -> new ResourceNotFoundException("Work Grade not found with id: " + request.getWorkGradeId()));

        Optional<EmpWorkGradeAssignment> existing = repository.findByEmployeeEmpNo(request.getEmpNo());
        EmpWorkGradeAssignment entity;
        
        if (existing.isPresent()) {
            entity = existing.get();
            entity.setWorkGrade(workGrade);
            entity.setEffectiveDate(request.getEffectiveDate());
            entity.setStatus("PENDING_APPROVAL");
            entity.setSkill(request.getSkill());
        } else {
            entity = EmpWorkGradeAssignment.builder()
                    .employee(employee)
                    .workGrade(workGrade)
                    .effectiveDate(request.getEffectiveDate())
                    .status("PENDING_APPROVAL")
                    .skill(request.getSkill())
                    .build();
        }

        applyAdditionalFields(entity, request, workGrade);

        return mapper.toResponse(repository.save(entity));
    }

    @Override
    @Transactional
    public EmpWorkGradeAssignmentResponse updateAssignment(Long id, EmpWorkGradeAssignmentRequest request) {
        EmpWorkGradeAssignment entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Assignment not found with id: " + id));

        if (request.getWorkGradeId() != null && !entity.getWorkGrade().getWorkGradeId().equals(request.getWorkGradeId())) {
            MasterWorkGrade workGrade = masterWorkGradeRepository.findById(request.getWorkGradeId())
                    .orElseThrow(() -> new ResourceNotFoundException("Work Grade not found with id: " + request.getWorkGradeId()));
            entity.setWorkGrade(workGrade);
        }

        if (request.getEffectiveDate() != null) {
            entity.setEffectiveDate(request.getEffectiveDate());
        }
        if (request.getStatus() != null) {
            entity.setStatus(request.getStatus());
        }
        if (request.getSkill() != null) {
            entity.setSkill(request.getSkill());
        }

        applyAdditionalFields(entity, request, entity.getWorkGrade());

        return mapper.toResponse(repository.save(entity));
    }

    @Override
    public EmpWorkGradeAssignmentResponse getAssignmentById(Long id) {
        EmpWorkGradeAssignment entity = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Assignment not found with id: " + id));
        return mapper.toResponse(entity);
    }

    @Override
    @Transactional
    public void deleteAssignment(Long id) {
        if (!repository.existsById(id)) {
            throw new ResourceNotFoundException("Assignment not found with id: " + id);
        }
        repository.deleteById(id);
    }

    @Override
    public Page<EmpWorkGradeAssignmentResponse> searchAssignments(
            String searchTerm,
            String status,
            Integer workGradeId,
            Integer branchId,
            Integer departmentId,
            Integer divisionId,
            Integer salaryCategoryId,
            String gender,
            Integer accommodationId,
            Pageable pageable) {
        Page<Long> idPage;
        String normalizedGender = (gender != null && !gender.isBlank()) ? gender.trim() : null;
        boolean hasFilters = (workGradeId != null) || (branchId != null) || (departmentId != null) || (divisionId != null)
                || (salaryCategoryId != null) || (normalizedGender != null) || (accommodationId != null);
        if (hasFilters || (searchTerm != null && !searchTerm.trim().isEmpty())) {
            idPage = repository.findIdsWithFilters(
                    searchTerm != null ? searchTerm.trim() : null,
                    status,
                    workGradeId,
                    branchId,
                    departmentId,
                    divisionId,
                    salaryCategoryId,
                    normalizedGender,
                    accommodationId,
                    pageable);
        } else {
            idPage = repository.findIdsByStatus(status, pageable);
        }

        if (idPage.isEmpty()) {
            return Page.empty(pageable);
        }

        List<EmpWorkGradeAssignment> entities = repository.findAllByIdsWithCollections(idPage.getContent());
        Map<Long, EmpWorkGradeAssignment> entityMap = entities.stream()
                .collect(Collectors.toMap(EmpWorkGradeAssignment::getId, e -> e));

        List<EmpWorkGradeAssignmentResponse> responses = idPage.getContent().stream()
                .map(entityMap::get)
                .filter(Objects::nonNull)
                .map(mapper::toResponse)
                .collect(Collectors.toList());

        return new PageImpl<>(responses, pageable, idPage.getTotalElements());
    }

    @Override
    @Transactional
    public void bulkUpdateStatus(List<Long> ids, String status) {
        List<EmpWorkGradeAssignment> assignments = repository.findAllById(ids);
        for (EmpWorkGradeAssignment assignment : assignments) {
            assignment.setStatus(status);
        }
        repository.saveAll(assignments);
    }

    private void applyAdditionalFields(EmpWorkGradeAssignment entity, EmpWorkGradeAssignmentRequest request, MasterWorkGrade primaryWorkGrade) {
        if ("Multiskill".equalsIgnoreCase(entity.getSkill())
                && (request.getAdditionalWorkGradeIds() == null || request.getAdditionalWorkGradeIds().isEmpty())) {
            throw new ValidationException("Multiskill needs at least two work grades. Select another grade or change the skill.");
        }
        if (request.getAdditionalWorkGradeIds() != null && !request.getAdditionalWorkGradeIds().isEmpty()) {
            List<MasterWorkGrade> additionalWorkGrades = masterWorkGradeRepository.findAllById(request.getAdditionalWorkGradeIds());
            if (additionalWorkGrades.size() != request.getAdditionalWorkGradeIds().size()) {
                throw new ResourceNotFoundException("One or more Additional Work Grades not found");
            }
            if (entity.getAdditionalWorkGrades() != null) {
                entity.getAdditionalWorkGrades().clear();
                entity.getAdditionalWorkGrades().addAll(additionalWorkGrades);
            } else {
                entity.setAdditionalWorkGrades(new HashSet<>(additionalWorkGrades));
            }
        } else {
            if (entity.getAdditionalWorkGrades() != null) {
                entity.getAdditionalWorkGrades().clear();
            } else {
                entity.setAdditionalWorkGrades(new HashSet<>());
            }
        }

        BigDecimal increment = request.getIncrementSalary();
        if (increment == null && entity.getIncrementSalary() != null) {
            increment = entity.getIncrementSalary(); // Fallback to existing if not provided
        } else if (increment == null) {
            increment = BigDecimal.ZERO;
        }
        
        entity.setIncrementSalary(increment);

        BigDecimal baseSalary = primaryWorkGrade.getSalary() != null ? primaryWorkGrade.getSalary() : BigDecimal.ZERO;

        if ("Multiskill".equalsIgnoreCase(entity.getSkill()) && entity.getAdditionalWorkGrades() != null && !entity.getAdditionalWorkGrades().isEmpty()) {
            entity.setTotalSalary(baseSalary.add(increment));
        } else {
            entity.setTotalSalary(baseSalary);
            entity.setIncrementSalary(null);
            if (entity.getAdditionalWorkGrades() != null) {
                entity.getAdditionalWorkGrades().clear();
            }
        }
    }
}
