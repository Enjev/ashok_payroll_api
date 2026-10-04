package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.MasterSalaryCalculationSettingRequest;
import com.jeevantech.payroll.entity.master.MasterSalaryCalculationSetting;
import com.jeevantech.payroll.service.salary.engine.CalculationType;
import com.jeevantech.payroll.service.salary.engine.SalaryType;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterSalaryCalculationSettingRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class MasterSalaryCalculationSettingService {

    private final MasterSalaryCalculationSettingRepository salaryCalculationSettingRepository;
    private final MasterSalaryCategoryRepository salaryCategoryRepository;
    private final com.jeevantech.payroll.repository.master.MasterCommonLookupRepository lookupRepository;

    public Page<MasterSalaryCalculationSetting> searchSettings(String search, Pageable pageable) {
        if (search == null || search.trim().isEmpty()) {
            return salaryCalculationSettingRepository.findAll(pageable);
        }
        return salaryCalculationSettingRepository.searchSalaryCalculationSettings(search, pageable);
    }

    public MasterSalaryCalculationSetting getSettingById(Integer id) {
        return salaryCalculationSettingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Salary Calculation Setting not found with ID: " + id));
    }

    public MasterSalaryCalculationSetting getSettingBySalaryCategoryId(Integer categoryId) {
        return salaryCalculationSettingRepository.findBySalaryCategoryId(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("No Salary Calculation Setting found for category ID: " + categoryId));
    }

    @Transactional
    public MasterSalaryCalculationSetting createSetting(MasterSalaryCalculationSettingRequest request) {
        SalaryType salaryType = SalaryType.parseStrict(request.getSalaryType());
        CalculationType calculationType = validateCombination(salaryType, request.getCalculationType());
        if (request.getSalaryCategoryId() == null) {
            throw new ValidationException("Salary Category ID is required");
        }

        MasterSalaryCategory category = salaryCategoryRepository.findById(request.getSalaryCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Salary Category not found"));
        validateAgainstCategory(salaryType, category);

        Optional<MasterSalaryCalculationSetting> existing = salaryCalculationSettingRepository.findBySalaryCategoryId(category.getId());
        if (existing.isPresent()) {
            throw new ValidationException("A Salary Calculation Setting already exists for this Salary Category. Please edit the existing one.");
        }

        MasterSalaryCalculationSetting setting = new MasterSalaryCalculationSetting();
        setting.setSalaryCategory(category);
        setting.setSalaryType(salaryType.name());
        setting.setCalculationType(calculationType == null ? null : calculationType.storedLabel());
        setting.setIsActive(request.getIsActive() == null || request.getIsActive());
        return salaryCalculationSettingRepository.save(setting);
    }

    @Transactional
    public MasterSalaryCalculationSetting updateSetting(Integer id, MasterSalaryCalculationSettingRequest request) {
        SalaryType salaryType = SalaryType.parseStrict(request.getSalaryType());
        CalculationType calculationType = validateCombination(salaryType, request.getCalculationType());
        MasterSalaryCalculationSetting existing = getSettingById(id);

        MasterSalaryCategory category = existing.getSalaryCategory();
        if (request.getSalaryCategoryId() != null && !category.getId().equals(request.getSalaryCategoryId())) {
            category = salaryCategoryRepository.findById(request.getSalaryCategoryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Salary Category not found"));
            Optional<MasterSalaryCalculationSetting> duplicate = salaryCalculationSettingRepository.findBySalaryCategoryId(category.getId());
            if (duplicate.isPresent() && !duplicate.get().getId().equals(id)) {
                throw new ValidationException("Another Salary Calculation Setting already exists for this Salary Category.");
            }
            existing.setSalaryCategory(category);
        }
        validateAgainstCategory(salaryType, category);

        existing.setSalaryType(salaryType.name());
        existing.setCalculationType(calculationType == null ? null : calculationType.storedLabel());
        if (request.getIsActive() != null) {
            existing.setIsActive(request.getIsActive());
        }
        return salaryCalculationSettingRepository.save(existing);
    }

    /**
     * Allowed combinations: MONTHLY with ACTUAL_MONTH_DAYS / FIXED_30_DAYS / FIXED_26_DAYS;
     * WEEKLY with 7_DAYS / 6_DAYS / 5_DAYS; DAILY has no denominator so no calculation type.
     * Returns the parsed calculation type (null for DAILY).
     */
    static CalculationType validateCombination(SalaryType salaryType, String rawCalculationType) {
        boolean blank = rawCalculationType == null || rawCalculationType.isBlank();
        if (salaryType == SalaryType.DAILY) {
            if (!blank) {
                throw new ValidationException("A DAILY salary type has no calculation type. Leave it empty (got '"
                        + rawCalculationType.trim() + "').");
            }
            return null;
        }
        if (blank) {
            throw new ValidationException("Calculation type is required for " + salaryType + " salary type");
        }
        CalculationType calculationType = CalculationType.parseStrict(rawCalculationType);
        if (!calculationType.isAllowedFor(salaryType)) {
            String allowed = salaryType == SalaryType.MONTHLY
                    ? "ACTUAL_MONTH_DAYS, FIXED_30_DAYS or FIXED_26_DAYS"
                    : "7_DAYS, 6_DAYS or 5_DAYS";
            throw new ValidationException(salaryType + " salary type cannot use calculation type "
                    + calculationType.storedLabel() + ". Allowed: " + allowed);
        }
        return calculationType;
    }

    /** The setting's salary type must match the category's salary type (the category is the source of truth). */
    private void validateAgainstCategory(SalaryType settingType, MasterSalaryCategory category) {
        if (category.getSalaryType() == null) {
            return;
        }
        lookupRepository.findById(category.getSalaryType()).ifPresent(lookup -> {
            SalaryType categoryType = SalaryType.fromLabel(lookup.getLookupValue());
            if (categoryType != settingType) {
                throw new ValidationException("Salary type " + settingType + " does not match the salary type of category '"
                        + category.getCategoryName() + "' (" + categoryType + "). Change the category's salary type first, "
                        + "or choose " + categoryType + " here.");
            }
        });
    }
}
