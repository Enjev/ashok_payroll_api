package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.MasterPermissionSettingRequest;
import com.jeevantech.payroll.dto.response.master.MasterPermissionSettingResponse;
import com.jeevantech.payroll.entity.master.MasterPermissionSetting;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterPermissionSettingRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@RequiredArgsConstructor
public class MasterPermissionSettingService {

    private final MasterPermissionSettingRepository permissionSettingRepository;
    private final MasterSalaryCategoryRepository salaryCategoryRepository;

    @Transactional(readOnly = true)
    public Page<MasterPermissionSettingResponse> searchPermissionSettings(String search, Pageable pageable) {
        String searchParam = (search == null || search.trim().isEmpty()) ? null : search.trim();
        Page<MasterPermissionSetting> page = permissionSettingRepository.searchPermissionSettings(searchParam, pageable);
        return page.map(this::mapToResponse);
    }

    @Transactional
    public MasterPermissionSettingResponse createSetting(MasterPermissionSettingRequest request) {
        MasterSalaryCategory category = salaryCategoryRepository.findById(request.getSalaryCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Salary category not found"));

        Optional<MasterPermissionSetting> existing = permissionSettingRepository.findBySalaryCategoryId(category.getId());
        if (existing.isPresent()) {
            throw new ValidationException("Permission setting already exists for this salary category");
        }

        MasterPermissionSetting setting = new MasterPermissionSetting();
        setting.setSalaryCategory(category);
        updateEntityFromRequest(setting, request);

        setting = permissionSettingRepository.save(setting);
        return mapToResponse(setting);
    }

    @Transactional
    public MasterPermissionSettingResponse updateSetting(Integer id, MasterPermissionSettingRequest request) {
        MasterPermissionSetting setting = permissionSettingRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Permission setting not found"));

        if (!setting.getSalaryCategory().getId().equals(request.getSalaryCategoryId())) {
            throw new ValidationException("Cannot change salary category of an existing setting");
        }

        updateEntityFromRequest(setting, request);
        setting = permissionSettingRepository.save(setting);
        return mapToResponse(setting);
    }

    private void updateEntityFromRequest(MasterPermissionSetting setting, MasterPermissionSettingRequest request) {
        setting.setIsPermissionAllowed(request.getIsPermissionAllowed());
        if (Boolean.TRUE.equals(request.getIsPermissionAllowed())) {
            // H6: Enforce non-null, positive totalHours and slots when permission is allowed
            if (request.getTotalHours() == null || request.getTotalHours() <= 0) {
                throw new ValidationException("Total hours must be provided and greater than 0 when permission is allowed");
            }
            if (request.getSlots() == null || request.getSlots() <= 0) {
                throw new ValidationException("Slots must be provided and greater than 0 when permission is allowed");
            }
            setting.setTotalHours(request.getTotalHours());
            setting.setSlots(request.getSlots());
        } else {
            setting.setTotalHours(null);
            setting.setSlots(null);
        }
        setting.setIsActive(request.getIsActive() != null ? request.getIsActive() : true);
    }

    private MasterPermissionSettingResponse mapToResponse(MasterPermissionSetting setting) {
        return MasterPermissionSettingResponse.builder()
                .id(setting.getId())
                .salaryCategoryId(setting.getSalaryCategory().getId())
                .salaryCategoryName(setting.getSalaryCategory().getCategoryName())
                .isPermissionAllowed(setting.getIsPermissionAllowed())
                .totalHours(setting.getTotalHours())
                .slots(setting.getSlots())
                .isActive(setting.getIsActive())
                .build();
    }
}
