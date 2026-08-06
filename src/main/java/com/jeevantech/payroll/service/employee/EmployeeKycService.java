package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.KycDetailDTO;
import com.jeevantech.payroll.dto.response.employee.KycResponse;
import com.jeevantech.payroll.entity.employee.EmpKycDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.mapper.employee.KycMapper;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Service for managing employee KYC/document details.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeKycService {

    private final MasterCommonLookupRepository lookupRepository;
    private final KycMapper kycMapper;

    /**
     * Save or update KYC details for an employee.
     * Clears and rebuilds the KYC list (no ID in DTO).
     */
    @Transactional
    public void saveKycDetails(EmpMaster employee, List<KycDetailDTO> dtos) {
        if (dtos == null) {
            return;
        }

        List<EmpKycDetail> existingKyc = employee.getKycDetails();
        if (existingKyc == null) {
            existingKyc = new ArrayList<>();
            employee.setKycDetails(existingKyc);
        }

        // Map existing by ID for quick lookup
        java.util.Map<Integer, EmpKycDetail> kycMap = existingKyc.stream()
                .filter(k -> k.getId() != null)
                .collect(java.util.stream.Collectors.toMap(EmpKycDetail::getId, k -> k));

        List<EmpKycDetail> updatedKycList = new ArrayList<>();

        for (KycDetailDTO dto : dtos) {
            EmpKycDetail kyc;
            if (dto.getKycDetailId() != null && kycMap.containsKey(dto.getKycDetailId())) {
                // Update existing
                kyc = kycMap.get(dto.getKycDetailId());
                kycMap.remove(dto.getKycDetailId()); // Mark as kept
            } else {
                // Create new
                kyc = EmpKycDetail.builder()
                        .employee(employee)
                        .build();
            }
            updateKycDetail(kyc, employee, dto);
            updatedKycList.add(kyc);
        }

        // Records remaining in kycMap are orphans, they will be removed by orphanRemoval=true
        // Update the collection
        existingKyc.clear();
        existingKyc.addAll(updatedKycList);
    }

    /**
     * Update an EmpKycDetail from DTO fields.
     */
    private void updateKycDetail(EmpKycDetail kyc, EmpMaster employee, KycDetailDTO dto) {
        kyc.setKycNo(dto.getKycNo());
        kyc.setNameInKyc(dto.getNameInKyc());
        kyc.setExpiryDate(dto.getExpiryDate());
        kyc.setAttachment(dto.getAttachment());
        kyc.setAttachmentBack(dto.getAttachmentBack());
        kyc.setIssuingAuthority(dto.getIssuingAuthority());
        kyc.setIssueDate(dto.getIssueDate());

        // Handle KYC type
        if (dto.getKycTypeId() != null) {
            kyc.setKycType(getLookupByCategory(dto.getKycTypeId(), "KYC_TYPE", "kycType"));
        } else if (dto.getKycType() != null) {
            lookupRepository.findByCategoryCodeAndLookupValue("KYC_TYPE", dto.getKycType())
                    .ifPresent(kyc::setKycType);
        }
    }
    public List<KycResponse> buildKycResponses(List<EmpKycDetail> kycDetails) {
        if (kycDetails == null || kycDetails.isEmpty()) {
            return new ArrayList<>();
        }
        return kycMapper.toResponseList(kycDetails);
    }

    /**
     * Build a single KycResponse from entity using MapStruct.
     */
    public KycResponse buildKycResponse(EmpKycDetail kyc) {
        if (kyc == null) {
            return null;
        }
        return kycMapper.toResponse(kyc);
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
