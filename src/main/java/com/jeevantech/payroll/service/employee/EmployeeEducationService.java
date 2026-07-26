package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.EducationDetailDTO;
import com.jeevantech.payroll.dto.response.employee.EducationResponse;
import com.jeevantech.payroll.entity.employee.EmpEducationDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.mapper.employee.EducationMapper;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterEduTreeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Service for managing employee education details.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeEducationService {

    private final MasterCommonLookupRepository lookupRepository;
    private final MasterEduTreeRepository eduTreeRepository;
    private final EducationMapper educationMapper;

    /**
     * Save or update education details for an employee.
     * Clears and rebuilds the education list (no ID in DTO).
     */
    @Transactional
    public void saveEducationDetails(EmpMaster employee, List<EducationDetailDTO> dtos) {
        if (dtos == null) {
            return;
        }

        List<EmpEducationDetail> existingEdu = employee.getEducationDetails();
        if (existingEdu == null) {
            existingEdu = new ArrayList<>();
            employee.setEducationDetails(existingEdu);
        }

        java.util.Map<Integer, EmpEducationDetail> eduMap = existingEdu.stream()
                .filter(e -> e.getId() != null)
                .collect(java.util.stream.Collectors.toMap(EmpEducationDetail::getId, e -> e));

        List<EmpEducationDetail> updatedEduList = new ArrayList<>();

        for (EducationDetailDTO dto : dtos) {
            EmpEducationDetail edu;
            if (dto.getEducationDetailId() != null && eduMap.containsKey(dto.getEducationDetailId())) {
                edu = eduMap.get(dto.getEducationDetailId());
                eduMap.remove(dto.getEducationDetailId());
            } else {
                edu = EmpEducationDetail.builder()
                        .employee(employee)
                        .build();
            }
            updateEducationDetail(edu, employee, dto);
            updatedEduList.add(edu);
        }

        existingEdu.clear();
        existingEdu.addAll(updatedEduList);
    }

    /**
     * Update an EmpEducationDetail from DTO fields.
     */
    private void updateEducationDetail(EmpEducationDetail edu, EmpMaster employee, EducationDetailDTO dto) {
        edu.setScore(dto.getScore() != null ? dto.getScore()
                : (dto.getPercentage() != null ? String.valueOf(dto.getPercentage()) : null));
        edu.setYearPass(dto.getYearPass() != null ? dto.getYearPass() : dto.getPassingYear());

        // Handle qualification
        if (dto.getQualificationId() != null) {
            edu.setQualification(getLookupByCategory(dto.getQualificationId(), "QUAL", "qualification"));
        } else if (dto.getQualification() != null) {
            lookupRepository.findByCategoryCodeAndLookupValue("QUAL", dto.getQualification())
                    .ifPresent(edu::setQualification);
        }

        // Handle college department/specialization
        if (dto.getClgDepartment() != null) {
            edu.setCollegeDepartment(getLookupByCategory(dto.getClgDepartment(), "EDU_DEPT", "collegeDepartment"));
        } else if (dto.getSpecialization() != null) {
            lookupRepository.findByCategoryCodeAndLookupValue("EDU_DEPT", dto.getSpecialization())
                    .ifPresent(edu::setCollegeDepartment);
        }

        // Handle university/board
        if (dto.getUniversityBoardId() != null) {
            eduTreeRepository.findById(dto.getUniversityBoardId()).ifPresent(edu::setUniversityBoard);
        } else if (dto.getUniversityBoard() != null) {
            eduTreeRepository.findByNodeName(dto.getUniversityBoard()).ifPresent(edu::setUniversityBoard);
        }

        // Handle institute
        if (dto.getInstituteNodeId() != null) {
            eduTreeRepository.findById(dto.getInstituteNodeId()).ifPresent(edu::setInstitute);
        } else if (dto.getInstituteName() != null) {
            eduTreeRepository.findByNodeName(dto.getInstituteName()).ifPresent(edu::setInstitute);
        }
    }
    public List<EducationResponse> buildEducationResponses(List<EmpEducationDetail> educationDetails) {
        if (educationDetails == null || educationDetails.isEmpty()) {
            return new ArrayList<>();
        }
        return educationMapper.toResponseList(educationDetails);
    }

    /**
     * Build a single EducationResponse from entity using MapStruct.
     */
    public EducationResponse buildEducationResponse(EmpEducationDetail edu) {
        if (edu == null) {
            return null;
        }
        return educationMapper.toResponse(edu);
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

