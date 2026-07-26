package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.ExperienceDetailDTO;
import com.jeevantech.payroll.dto.response.employee.ExperienceResponse;
import com.jeevantech.payroll.entity.employee.EmpExperienceDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.mapper.employee.ExperienceMapper;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Service for managing employee work experience details.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeExperienceService {

    private final MasterCommonLookupRepository lookupRepository;
    private final ExperienceMapper experienceMapper;

    /**
     * Save or update experience details for an employee.
     * Clears and rebuilds the experience list (no ID in DTO).
     */
    @Transactional
    public void saveExperienceDetails(EmpMaster employee, List<ExperienceDetailDTO> dtos) {
        if (dtos == null) {
            return;
        }

        List<EmpExperienceDetail> existingExp = employee.getExperienceDetails();
        if (existingExp == null) {
            existingExp = new ArrayList<>();
            employee.setExperienceDetails(existingExp);
        }

        java.util.Map<Integer, EmpExperienceDetail> expMap = existingExp.stream()
                .filter(e -> e.getId() != null)
                .collect(java.util.stream.Collectors.toMap(EmpExperienceDetail::getId, e -> e));

        List<EmpExperienceDetail> updatedExpList = new ArrayList<>();

        for (ExperienceDetailDTO dto : dtos) {
            EmpExperienceDetail exp;
            if (dto.getExperienceDetailId() != null && expMap.containsKey(dto.getExperienceDetailId())) {
                exp = expMap.get(dto.getExperienceDetailId());
                expMap.remove(dto.getExperienceDetailId());
            } else {
                exp = EmpExperienceDetail.builder()
                        .employee(employee)
                        .build();
            }
            updateExperienceDetail(exp, employee, dto);
            updatedExpList.add(exp);
        }

        existingExp.clear();
        existingExp.addAll(updatedExpList);
    }

    /**
     * Update an EmpExperienceDetail from DTO fields.
     */
    private void updateExperienceDetail(EmpExperienceDetail exp, EmpMaster employee, ExperienceDetailDTO dto) {
        exp.setResponsibility(dto.getResponsibility());
        exp.setSalary(dto.getSalary() != null ? dto.getSalary().toString() : null);
        exp.setSpecialitySkill(dto.getSpecialitySkill());
        exp.setPeriod(dto.getPeriod() != null ? dto.getPeriod()
                : (dto.getYearsOfExperience() != null ? String.valueOf(dto.getYearsOfExperience()) : null));

        // Handle designation
        if (dto.getExpDesignationId() != null) {
            exp.setDesignation(getLookupByCategory(dto.getExpDesignationId(), "DESG", "expDesignation"));
        } else if (dto.getDesignation() != null) {
            lookupRepository.findByCategoryCodeAndLookupValue("DESG", dto.getDesignation())
                    .ifPresent(exp::setDesignation);
        }

        // Handle company
        if (dto.getCompanyId() != null) {
            exp.setCompany(getLookupByCategory(dto.getCompanyId(), "COMPANY", "company"));
        } else if (dto.getCompanyName() != null) {
            lookupRepository.findByCategoryCodeAndLookupValue("COMPANY", dto.getCompanyName())
                    .ifPresent(exp::setCompany);
        }
    }
    public List<ExperienceResponse> buildExperienceResponses(List<EmpExperienceDetail> experienceDetails) {
        if (experienceDetails == null || experienceDetails.isEmpty()) {
            return new ArrayList<>();
        }
        return experienceMapper.toResponseList(experienceDetails);
    }

    /**
     * Build a single ExperienceResponse from entity using MapStruct.
     */
    public ExperienceResponse buildExperienceResponse(EmpExperienceDetail exp) {
        if (exp == null) {
            return null;
        }
        return experienceMapper.toResponse(exp);
    }

    /**
     * Get lookup by ID with category validation.
     */
    private MasterCommonLookup getLookupByCategory(Integer lookupId, String expectedCategory, String fieldName) {
        java.util.Optional<MasterCommonLookup> opt = lookupRepository.findById(lookupId);
        if (opt.isEmpty()) {
            log.warn("Lookup not found for {} id: {} — skipping field update", fieldName, lookupId);
            return null;
        }
        MasterCommonLookup lookup = opt.get();
        if (!expectedCategory.equals(lookup.getCategoryCode())) {
            log.warn("Lookup id {} belongs to category '{}' but expected '{}' for field '{}' — skipping",
                    lookupId, lookup.getCategoryCode(), expectedCategory, fieldName);
            return null;
        }
        return lookup;
    }
}
