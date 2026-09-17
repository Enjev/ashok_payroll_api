package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.FamilyDetailDTO;
import com.jeevantech.payroll.dto.response.employee.FamilyResponse;
import com.jeevantech.payroll.entity.employee.EmpFamilyDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.mapper.employee.FamilyMapper;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Service for managing employee family details.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeFamilyService {

    private final MasterCommonLookupRepository lookupRepository;
    private final FamilyMapper familyMapper;

    /**
     * Save or update family details for an employee.
     * Clears and rebuilds the family list (no ID in DTO).
     */
    @Transactional
    public void saveFamilyDetails(EmpMaster employee, List<FamilyDetailDTO> dtos) {
        if (dtos == null) {
            return;
        }

        List<EmpFamilyDetail> existingFamily = employee.getFamilyDetails();
        if (existingFamily == null) {
            existingFamily = new ArrayList<>();
            employee.setFamilyDetails(existingFamily);
        }

        java.util.Map<Integer, EmpFamilyDetail> familyMap = existingFamily.stream()
                .filter(f -> f.getId() != null)
                .collect(java.util.stream.Collectors.toMap(EmpFamilyDetail::getId, f -> f));

        List<EmpFamilyDetail> updatedFamilyList = new ArrayList<>();

        for (FamilyDetailDTO dto : dtos) {
            EmpFamilyDetail family;
            if (dto.getFamilyDetailId() != null && familyMap.containsKey(dto.getFamilyDetailId())) {
                family = familyMap.get(dto.getFamilyDetailId());
                familyMap.remove(dto.getFamilyDetailId());
            } else {
                family = EmpFamilyDetail.builder()
                        .employee(employee)
                        .build();
            }
            updateFamilyDetail(family, employee, dto);
            updatedFamilyList.add(family);
        }

        existingFamily.clear();
        existingFamily.addAll(updatedFamilyList);
    }

    /**
     * Update an EmpFamilyDetail from DTO fields.
     */
    private void updateFamilyDetail(EmpFamilyDetail family, EmpMaster employee, FamilyDetailDTO dto) {
        family.setRelationName(dto.getRelationName());
        family.setDob(dto.getDob());
        family.setHeirshipStatus(dto.getHeirshipStatus() != null ? dto.getHeirshipStatus() : false);
        family.setHeirshipPct(dto.getHeirshipPct());
        family.setOccupation(dto.getOccupation());
        family.setMobileNo(dto.getMobileNo());
        family.setUhIdNo(dto.getUhIdNo());

        // Handle relation type (supporting FAMILY_RELATION and legacy RELATION)
        if (dto.getRelationTypeId() != null) {
            MasterCommonLookup lookup = getLookupByCategory(dto.getRelationTypeId(), "FAMILY_RELATION", "relationType");
            if (lookup == null) {
                lookup = getLookupByCategory(dto.getRelationTypeId(), "RELATION", "relationType");
            }
            family.setRelationType(lookup);
        } else if (dto.getRelationType() != null) {
            lookupRepository.findByCategoryCodeAndLookupValue("FAMILY_RELATION", dto.getRelationType())
                    .or(() -> lookupRepository.findByCategoryCodeAndLookupValue("RELATION", dto.getRelationType()))
                    .ifPresent(family::setRelationType);
        }
    }
    public List<FamilyResponse> buildFamilyResponses(List<EmpFamilyDetail> familyDetails) {
        if (familyDetails == null || familyDetails.isEmpty()) {
            return new ArrayList<>();
        }
        return familyMapper.toResponseList(familyDetails);
    }

    /**
     * Build a single FamilyResponse from entity using MapStruct.
     */
    public FamilyResponse buildFamilyResponse(EmpFamilyDetail fam) {
        if (fam == null) {
            return null;
        }
        return familyMapper.toResponse(fam);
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
        boolean categoryMatches = expectedCategory.equals(lookup.getCategoryCode()) ||
                ("FAMILY_RELATION".equals(expectedCategory) && "RELATION".equals(lookup.getCategoryCode())) ||
                ("RELATION".equals(expectedCategory) && "FAMILY_RELATION".equals(lookup.getCategoryCode()));
        if (!categoryMatches) {
            log.warn("Lookup id {} belongs to category '{}' but expected '{}' for field '{}' — skipping",
                    lookupId, lookup.getCategoryCode(), expectedCategory, fieldName);
            return null;
        }
        return lookup;
    }
}
