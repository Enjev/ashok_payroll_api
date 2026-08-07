package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.entity.master.MasterSalaryCalculationSetting;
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
    public MasterSalaryCalculationSetting createSetting(MasterSalaryCalculationSetting setting) {
        if (setting.getSalaryCategory() == null || setting.getSalaryCategory().getId() == null) {
            throw new ValidationException("Salary Category ID is required");
        }

        MasterSalaryCategory category = salaryCategoryRepository.findById(setting.getSalaryCategory().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Salary Category not found"));

        Optional<MasterSalaryCalculationSetting> existing = salaryCalculationSettingRepository.findBySalaryCategoryId(category.getId());
        if (existing.isPresent()) {
            throw new ValidationException("A Salary Calculation Setting already exists for this Salary Category. Please edit the existing one.");
        }

        setting.setSalaryCategory(category);
        return salaryCalculationSettingRepository.save(setting);
    }

    @Transactional
    public MasterSalaryCalculationSetting updateSetting(Integer id, MasterSalaryCalculationSetting updatedSetting) {
        MasterSalaryCalculationSetting existing = getSettingById(id);

        if (updatedSetting.getSalaryCategory() != null && updatedSetting.getSalaryCategory().getId() != null) {
            if (!existing.getSalaryCategory().getId().equals(updatedSetting.getSalaryCategory().getId())) {
                MasterSalaryCategory category = salaryCategoryRepository.findById(updatedSetting.getSalaryCategory().getId())
                        .orElseThrow(() -> new ResourceNotFoundException("Salary Category not found"));
                
                Optional<MasterSalaryCalculationSetting> duplicate = salaryCalculationSettingRepository.findBySalaryCategoryId(category.getId());
                if (duplicate.isPresent() && !duplicate.get().getId().equals(id)) {
                    throw new ValidationException("Another Salary Calculation Setting already exists for this Salary Category.");
                }
                existing.setSalaryCategory(category);
            }
        }

        existing.setSalaryType(updatedSetting.getSalaryType());
        existing.setCalculationType(updatedSetting.getCalculationType());
        existing.setIsActive(updatedSetting.getIsActive() != null ? updatedSetting.getIsActive() : existing.getIsActive());

        return salaryCalculationSettingRepository.save(existing);
    }
}
