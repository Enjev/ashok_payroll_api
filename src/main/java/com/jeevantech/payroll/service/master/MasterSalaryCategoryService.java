package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.MasterSalaryCategoryRequest;
import com.jeevantech.payroll.dto.response.master.MasterSalaryCategoryResponse;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.service.salary.engine.SalaryType;
import com.jeevantech.payroll.entity.master.MasterSalaryStructure;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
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
public class MasterSalaryCategoryService {

    private final MasterSalaryCategoryRepository categoryRepository;
    private final MasterCommonLookupRepository lookupRepository;
    private final com.jeevantech.payroll.repository.master.MasterVariableRepository variableRepository;
    private final com.jeevantech.payroll.repository.master.MasterSalaryCalculationSettingRepository calculationSettingRepository;

    @Transactional
    public MasterSalaryCategoryResponse createCategory(MasterSalaryCategoryRequest request) {
        log.info("Creating new Salary Category: {}", request.getCategoryName());

        // Uniqueness check for category name
        if (categoryRepository.findByCategoryName(request.getCategoryName()).isPresent()) {
            throw new DuplicateResourceException("MasterSalaryCategory", "categoryName", request.getCategoryName());
        }

        MasterSalaryCategory category = new MasterSalaryCategory();
        category.setCategoryName(request.getCategoryName());
        category.setWorkingHours(request.getWorkingHours());
        category.setStatus(request.getStatus() != null ? request.getStatus() : 1);
        category.setOtEligible(request.getOtEligible() == null || request.getOtEligible());

        // Handle Salary Type (store as Integer lookup ID)
        if (request.getSalaryTypeId() != null) {
            category.setSalaryType(request.getSalaryTypeId());
        }

        // Handle Salary Structures
        if (request.getSalaryStructures() != null) {
            mapAndSaveStructures(category, request.getSalaryStructures());
        }

        MasterSalaryCategory saved = categoryRepository.save(category);
        log.info("Salary category created successfully with ID: {}", saved.getId());
        return mapToResponse(saved);
    }

    @Transactional
    public MasterSalaryCategoryResponse updateCategory(Integer id, MasterSalaryCategoryRequest request) {
        log.info("Updating Salary Category: {}", id);

        MasterSalaryCategory category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MasterSalaryCategory", "id", id));

        // Uniqueness check for category name (exclude self)
        categoryRepository.findByCategoryName(request.getCategoryName())
                .ifPresent(existing -> {
                    if (!existing.getId().equals(id)) {
                        throw new DuplicateResourceException("MasterSalaryCategory", "categoryName",
                                request.getCategoryName());
                    }
                });

        category.setCategoryName(request.getCategoryName());
        category.setWorkingHours(request.getWorkingHours());
        category.setStatus(request.getStatus() != null ? request.getStatus() : 1);
        if (request.getOtEligible() != null && !request.getOtEligible().equals(category.getOtEligible())) {
            // Takes effect on the next recompute of each day; days already paid are not revisited.
            log.info("Salary category {} ({}): overtime on working days {} -> {}", id, category.getCategoryName(),
                    category.getOtEligible(), request.getOtEligible());
            category.setOtEligible(request.getOtEligible());
        }

        // Handle Salary Type (store as Integer lookup ID)
        if (request.getSalaryTypeId() != null) {
            if (!request.getSalaryTypeId().equals(category.getSalaryType())) {
                ensureSalaryTypeChangeAllowed(category, request.getSalaryTypeId());
            }
            category.setSalaryType(request.getSalaryTypeId());
        }

        // Handle Salary Structures
        if (request.getSalaryStructures() != null) {
            mapAndSaveStructures(category, request.getSalaryStructures());
        }

        MasterSalaryCategory saved = categoryRepository.save(category);
        log.info("Salary category updated successfully with ID: {}", saved.getId());
        return mapToResponse(saved);
    }

    private void mapAndSaveStructures(MasterSalaryCategory category,
            List<MasterSalaryCategoryRequest.SalaryStructureRequest> structureRequests) {
        if (category.getSalaryStructures() == null) {
            category.setSalaryStructures(new java.util.ArrayList<>());
        }
        validateStructures(structureRequests);
        category.getSalaryStructures().clear();
        final MasterSalaryCategory finalCategory = category;
        category.getSalaryStructures().addAll(structureRequests.stream()
                .map(structReq -> {
                    MasterVariable variable = variableRepository.findById(structReq.getVariableId())
                            .orElseThrow(() -> new ResourceNotFoundException("MasterVariable", "id",
                                    structReq.getVariableId()));
                    return MasterSalaryStructure.builder()
                            .salaryCategory(finalCategory)
                            .variable(variable)
                            .value(structReq.getValue())
                            .valueType(structReq.getValueType().trim().toUpperCase())
                            .build();
                })
                .collect(Collectors.toList()));
    }

    /**
     * A category's salary type cannot be changed while a Salary Calculation Setting for it holds a different
     * type: the setting overrides the category in payroll, so the change would silently not apply (or would
     * leave a denominator that does not fit). The user must change or remove the setting first.
     */
    private void ensureSalaryTypeChangeAllowed(MasterSalaryCategory category, Integer newSalaryTypeId) {
        var setting = calculationSettingRepository.findBySalaryCategoryId(category.getId());
        if (setting.isEmpty() || setting.get().getSalaryType() == null) {
            return;
        }
        SalaryType settingType = SalaryType.fromLabel(setting.get().getSalaryType());
        SalaryType newType = lookupRepository.findById(newSalaryTypeId)
                .map(l -> SalaryType.fromLabel(l.getLookupValue()))
                .orElseThrow(() -> new ResourceNotFoundException("Salary type", "id", newSalaryTypeId));
        if (newType != settingType) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                    "Cannot change the salary type of '" + category.getCategoryName() + "' to " + newType
                    + ": its Salary Calculation Setting uses " + settingType
                    + ". Update or delete that setting first.");
        }
    }

    /** A percentage must be in (0, 100] and all percentages together at most 100; a fixed amount must be positive. */
    private void validateStructures(List<MasterSalaryCategoryRequest.SalaryStructureRequest> structures) {
        if (structures == null || structures.isEmpty()) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                    "A salary category needs at least one salary structure component. To keep the existing structure, leave it unchanged.");
        }
        java.math.BigDecimal hundred = new java.math.BigDecimal("100");
        java.math.BigDecimal percentTotal = java.math.BigDecimal.ZERO;
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (MasterSalaryCategoryRequest.SalaryStructureRequest s : structures) {
            if (!seen.add(s.getVariableId())) {
                throw new com.jeevantech.payroll.exception.ValidationException(
                        "The same variable cannot appear twice in a salary structure.");
            }
            if (s.getValue() == null || s.getValue().signum() <= 0) {
                throw new com.jeevantech.payroll.exception.ValidationException("Each component value must be greater than 0.");
            }
            if (s.getValueType() == null || s.getValueType().isBlank()) {
                throw new com.jeevantech.payroll.exception.ValidationException(
                        "Value type (PERCENTAGE or FIXED) is required for every component.");
            }
            if ("PERCENTAGE".equalsIgnoreCase(s.getValueType().trim())) {
                if (s.getValue().compareTo(hundred) > 0) {
                    throw new com.jeevantech.payroll.exception.ValidationException("A percentage cannot exceed 100.");
                }
                percentTotal = percentTotal.add(s.getValue());
            }
        }
        if (percentTotal.compareTo(hundred) > 0) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                    "Total percentage (" + percentTotal.stripTrailingZeros().toPlainString() + "%) exceeds 100%.");
        }
    }

    @Transactional(readOnly = true)
    public List<MasterSalaryCategoryResponse> getAllCategories() {
        return categoryRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }
    
    @Transactional(readOnly = true)
    public Page<MasterSalaryCategoryResponse> searchCategories(String searchTerm, Pageable pageable) {
        // Trim and normalize search term
        String normalizedSearchTerm = (searchTerm != null && !searchTerm.trim().isEmpty()) 
                ? searchTerm.trim() 
                : null;
        
        log.info("Searching salary categories with term: {}", normalizedSearchTerm);
        
        Page<MasterSalaryCategory> categories = categoryRepository.searchCategories(normalizedSearchTerm, pageable);
        return categories.map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public MasterSalaryCategoryResponse getCategoryById(Integer id) {
        MasterSalaryCategory category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MasterSalaryCategory", "id", id));
        return mapToResponse(category);
    }

    /**
     * Get a Salary Category with all its child variables.
     * This is a dedicated endpoint for fetching category structure for salary assignments.
     * 
     * @param id The category ID
     * @return CategoryVariablesResponse with all variables, their values, and types
     * @throws ResourceNotFoundException if category not found
     */
    @Transactional(readOnly = true)
    public com.jeevantech.payroll.dto.response.master.CategoryVariablesResponse getCategoryWithVariables(Integer id) {
        log.info("Fetching category with variables for categoryId: {}", id);
        
        MasterSalaryCategory category = categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MasterSalaryCategory", "id", id));
        
        return mapToCategoryVariablesResponse(category);
    }

    @Transactional
    public void deleteCategory(Integer id) {
        if (!categoryRepository.existsById(id)) {
            throw new ResourceNotFoundException("MasterSalaryCategory", "id", id);
        }
        categoryRepository.deleteById(id);
    }

    private MasterSalaryCategoryResponse mapToResponse(MasterSalaryCategory category) {
        MasterSalaryCategoryResponse response = MasterSalaryCategoryResponse.builder()
                .id(category.getId())
                .categoryName(category.getCategoryName())
                .workingHours(category.getWorkingHours())
                .status(category.getStatus())
                .otEligible(category.getOtEligible() == null || category.getOtEligible())
                .createdBy(category.getCreatedBy())
                .createdDateTime(category.getCreatedDateTime())
                .updatedBy(category.getUpdatedBy())
                .updatedDateTime(category.getUpdatedDateTime())
                .build();

        if (category.getSalaryType() != null) {
            response.setSalaryTypeId(category.getSalaryType());
            lookupRepository.findById(category.getSalaryType())
                    .ifPresent(lookup -> response.setSalaryTypeLabel(lookup.getLookupValue()));
        }

        if (category.getSalaryStructures() != null) {
            List<MasterSalaryCategoryResponse.SalaryStructureResponse> structures = category.getSalaryStructures()
                    .stream()
                    .map(struct -> MasterSalaryCategoryResponse.SalaryStructureResponse.builder()
                            .id(struct.getId())
                            .variableId(struct.getVariable().getId())
                            .variableName(struct.getVariable().getVariableName())
                            .variableType(struct.getVariable().getType())
                            .value(struct.getValue())
                            .valueType(struct.getValueType())
                            .build())
                    .collect(Collectors.toList());
            response.setSalaryStructures(structures);
        }

        return response;
    }

    /**
     * Map MasterSalaryCategory to CategoryVariablesResponse with detailed variable information.
     * Includes variable types, values, and relevant flags for each variable.
     */
    private com.jeevantech.payroll.dto.response.master.CategoryVariablesResponse mapToCategoryVariablesResponse(MasterSalaryCategory category) {
        
        com.jeevantech.payroll.dto.response.master.CategoryVariablesResponse response = 
            com.jeevantech.payroll.dto.response.master.CategoryVariablesResponse.builder()
                .categoryId(category.getId())
                .categoryName(category.getCategoryName())
                .workingHours(category.getWorkingHours())
                .status(category.getStatus())
                .build();

        // Set salary type label if present
        if (category.getSalaryType() != null) {
            response.setSalaryTypeId(category.getSalaryType());
            lookupRepository.findById(category.getSalaryType())
                    .ifPresent(lookup -> response.setSalaryTypeLabel(lookup.getLookupValue()));
        }

        // Map salary structures to variables with detailed info
        if (category.getSalaryStructures() != null && !category.getSalaryStructures().isEmpty()) {
            List<com.jeevantech.payroll.dto.response.master.CategoryVariablesResponse.VariableDetail> variables = 
                category.getSalaryStructures()
                    .stream()
                    .map(struct -> {
                        MasterVariable var = struct.getVariable();
                        
                        // Determine variable type label
                        String typeLabel = "Unknown";
                        if (var.getType() != null) {
                            typeLabel = switch(var.getType()) {
                                case 0 -> "Salary";
                                case 1 -> "Incentive";
                                case 2 -> "Deduction";
                                default -> "Unknown";
                            };
                        }
                        
                        return com.jeevantech.payroll.dto.response.master.CategoryVariablesResponse.VariableDetail.builder()
                                .variableId(var.getId())
                                .variableName(var.getVariableName())
                                .variableType(var.getType())
                                .variableTypeLabel(typeLabel)
                                .value(struct.getValue())
                                .valueType(struct.getValueType())
                                .pf(var.getPf())
                                .esi(var.getEsi())
                                .bonus(var.getBonus())
                                .el(var.getEl())
                                .gratuity(var.getGratuity())
                                .ot(var.getOt())
                                .build();
                    })
                    .collect(Collectors.toList());
            
            response.setVariables(variables);
        }

        return response;
    }
}
