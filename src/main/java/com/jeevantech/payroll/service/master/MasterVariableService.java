package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.MasterVariableRequest;
import com.jeevantech.payroll.dto.response.master.MasterVariableResponse;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.master.MasterVariableRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MasterVariableService {

    private final MasterVariableRepository masterVariableRepository;

    private static final int TYPE_SALARY = 0;
    private static final int TYPE_INCENTIVE = 1;
    private static final int TYPE_DEDUCTION = 2;

    @Transactional
    public MasterVariableResponse createOrUpdateVariable(MasterVariableRequest request) {
        // Enforce business rules based on type
        enforceTypeConstraints(request);

        MasterVariable variable;
        if (request.getId() != null) {
            variable = masterVariableRepository.findById(request.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("MasterVariable", "id", request.getId()));
            log.info("Updating variable: {}", request.getId());
            
            // Duplicate check for UPDATE
            if (request.getVariableName() != null && 
                masterVariableRepository.existsByVariableNameIgnoreCaseExcludingId(
                    request.getVariableName(), request.getId())) {
                throw new DuplicateResourceException(
                    String.format("A variable with the name '%s' already exists", request.getVariableName()));
            }
        } else {
            variable = new MasterVariable();
            log.info("Creating new variable");
            
            // Duplicate check for CREATE
            if (request.getVariableName() != null && 
                masterVariableRepository.existsByVariableNameIgnoreCase(request.getVariableName())) {
                throw new DuplicateResourceException(
                    String.format("A variable with the name '%s' already exists", request.getVariableName()));
            }
        }

        variable.setVariableName(request.getVariableName());
        variable.setType(request.getType());
        variable.setPf(request.getPf());
        variable.setEsi(request.getEsi());
        variable.setBonus(request.getBonus());
        variable.setEl(request.getEl());
        variable.setGratuity(request.getGratuity());
        variable.setOt(request.getOt());
        
        // Validate deactivation if status is changing from Active (1) to Inactive (0)
        if (request.getStatus() != null && request.getStatus() == 0 && 
            request.getId() != null && variable.getStatus() != null && variable.getStatus() == 1) {
            validateVariableDeactivation(request.getId(), request.getVariableName());
        }
        
        if (request.getStatus() != null) {
             variable.setStatus(request.getStatus());
        } else if (variable.getStatus() == null) {
             variable.setStatus(1); // Default active if not specified
        }

        variable = masterVariableRepository.save(variable);
        return mapToResponse(variable);
    }
    
    /**
     * Validate if variable can be deactivated.
     * Checks if there are salary structures using this variable.
     */
    private void validateVariableDeactivation(Integer variableId, String variableName) {
        long salaryStructureCount = masterVariableRepository.countSalaryStructuresByVariable(variableId);
        
        if (salaryStructureCount > 0) {
            throw new IllegalStateException(
                String.format("Cannot deactivate variable '%s'. %d salary structure%s currently using this variable. Please update salary structures before deactivating.",
                    variableName, salaryStructureCount, salaryStructureCount == 1 ? " is" : "s are"));
        }
    }

    private void enforceTypeConstraints(MasterVariableRequest request) {
        int type = request.getType();

        // 0 -> Salary: All flags allowed. No forced changes needed.
        
        if (type == TYPE_INCENTIVE) { // 1 -> Incentive
            // Only ESI is applicable. Others must be false.
            request.setPf(false);
            request.setBonus(false);
            request.setEl(false);
            request.setGratuity(false);
            request.setOt(false);
            // ESI can be true or false, so we leave it as is.
        } else if (type == TYPE_DEDUCTION) { // 2 -> Deduction
            // No flags applicable. All must be false.
            request.setPf(false);
            request.setEsi(false);
            request.setBonus(false);
            request.setEl(false);
            request.setGratuity(false);
            request.setOt(false);
        }
    }

    @Transactional(readOnly = true)
    public List<MasterVariableResponse> getAllVariables() {
        return masterVariableRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }
    
    @Transactional(readOnly = true)
    public Page<MasterVariableResponse> searchVariables(String searchTerm, Pageable pageable) {
        // Trim and normalize search term
        String normalizedSearchTerm = (searchTerm != null && !searchTerm.trim().isEmpty()) 
                ? searchTerm.trim() 
                : null;
        
        log.info("Searching variables with term: {}", normalizedSearchTerm);
        
        Page<MasterVariable> variables = masterVariableRepository.searchVariables(normalizedSearchTerm, pageable);
        return variables.map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public MasterVariableResponse getVariableById(Integer id) {
        MasterVariable variable = masterVariableRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MasterVariable", "id", id));
        return mapToResponse(variable);
    }

    @Transactional
    public MasterVariableResponse updateStatus(Integer id, Integer status) {
        MasterVariable variable = masterVariableRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MasterVariable", "id", id));
        variable.setStatus(status);
        variable = masterVariableRepository.save(variable);
        return mapToResponse(variable);
    }

    private MasterVariableResponse mapToResponse(MasterVariable variable) {
        return MasterVariableResponse.builder()
                .id(variable.getId())
                .variableName(variable.getVariableName())
                .type(variable.getType())
                .typeDescription(getTypeDescription(variable.getType()))
                .pf(variable.getPf())
                .esi(variable.getEsi())
                .bonus(variable.getBonus())
                .el(variable.getEl())
                .gratuity(variable.getGratuity())
                .ot(variable.getOt())
                .status(variable.getStatus())
                .createdBy(variable.getCreatedBy())
                .createdDateTime(variable.getCreatedDateTime())
                .updatedBy(variable.getUpdatedBy())
                .updatedDateTime(variable.getUpdatedDateTime())
                .build();
    }

    private String getTypeDescription(Integer type) {
        if (type == null) return "Unknown";
        switch (type) {
            case TYPE_SALARY: return "Salary";
            case TYPE_INCENTIVE: return "Incentive";
            case TYPE_DEDUCTION: return "Deduction";
            default: return "Unknown";
        }
    }
}
