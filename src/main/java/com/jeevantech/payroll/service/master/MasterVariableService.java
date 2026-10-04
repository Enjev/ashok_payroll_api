package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.MasterVariableRequest;
import com.jeevantech.payroll.dto.response.master.MasterVariableResponse;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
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
            enforceNameAndTypeAreNotChangedWhileInUse(variable, request);
            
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
    
    /** Where a variable is used, as counts per kind. */
    record Usage(long salaryStructures, long salaryAssignments, long foodRules, long travelRules,
                 long attendanceRewards, long allowanceDeductionAssignments) {
        boolean inUse() {
            return total() > 0;
        }

        long total() {
            return salaryStructures + salaryAssignments + foodRules + travelRules + attendanceRewards
                    + allowanceDeductionAssignments;
        }

        String describe() {
            java.util.List<String> parts = new java.util.ArrayList<>();
            if (salaryStructures > 0) parts.add(salaryStructures + " salary category structure(s)");
            if (salaryAssignments > 0) parts.add(salaryAssignments + " employee salary assignment(s)");
            if (foodRules > 0) parts.add(foodRules + " food deduction rule(s)");
            if (travelRules > 0) parts.add(travelRules + " travel deduction rule(s)");
            if (attendanceRewards > 0) parts.add(attendanceRewards + " attendance reward rule(s)");
            if (allowanceDeductionAssignments > 0) parts.add(allowanceDeductionAssignments + " allowance/deduction assignment(s)");
            return String.join(", ", parts);
        }
    }

    Usage usageOf(Integer variableId) {
        return new Usage(
                masterVariableRepository.countSalaryStructuresByVariable(variableId),
                masterVariableRepository.countSalaryAssignmentsByVariable(variableId),
                masterVariableRepository.countActiveFoodRulesByVariable(variableId),
                masterVariableRepository.countActiveTravelRulesByVariable(variableId),
                masterVariableRepository.countActiveAttendanceRewardsByVariable(variableId),
                masterVariableRepository.countActiveAllowanceDeductionAssignmentsByVariable(variableId));
    }

    /**
     * Validate if variable can be deactivated: refused while any salary category, salary assignment,
     * food/travel/attendance-reward rule or allowance/deduction assignment uses it.
     */
    private void validateVariableDeactivation(Integer variableId, String variableName) {
        Usage usage = usageOf(variableId);
        if (usage.inUse()) {
            throw new ValidationException(String.format(
                    "Cannot deactivate variable '%s' because it is in use: %s. Remove it from these first.",
                    variableName, usage.describe()));
        }
    }

    /** The name and type of a variable in use cannot change (payroll rules and past assignments depend on them). */
    private void enforceNameAndTypeAreNotChangedWhileInUse(MasterVariable existing, MasterVariableRequest request) {
        boolean nameChanged = request.getVariableName() != null
                && !request.getVariableName().trim().equals(existing.getVariableName() == null ? "" : existing.getVariableName().trim());
        boolean typeChanged = request.getType() != null && !request.getType().equals(existing.getType());
        if (!nameChanged && !typeChanged) {
            return;
        }
        Usage usage = usageOf(existing.getId());
        if (usage.inUse()) {
            throw new ValidationException(String.format(
                    "Cannot change the %s of variable '%s' because it is in use: %s. Create a new variable instead.",
                    nameChanged && typeChanged ? "name and type" : nameChanged ? "name" : "type",
                    existing.getVariableName(), usage.describe()));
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
        if (status != null && status == 0 && variable.getStatus() != null && variable.getStatus() == 1) {
            validateVariableDeactivation(id, variable.getVariableName());
        }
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
