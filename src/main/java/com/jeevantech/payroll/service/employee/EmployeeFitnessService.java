package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.FitnessDetailDTO;
import com.jeevantech.payroll.dto.response.employee.FitnessResponse;
import com.jeevantech.payroll.entity.employee.EmpFitnessDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.mapper.employee.FitnessMapper;
import com.jeevantech.payroll.repository.employee.EmpFitnessDetailRepository;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service for managing employee fitness/health details.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeFitnessService {

    private final MasterCommonLookupRepository lookupRepository;
    private final FitnessMapper fitnessMapper;
    private final EmpFitnessDetailRepository fitnessDetailRepository;

    /**
     * Save or update fitness details for an employee.
     */
    @Transactional
    public void saveFitnessDetail(EmpMaster employee, FitnessDetailDTO dto) {
        if (dto == null) {
            return;
        }

        // Existing row for this employee, if any (updates of existing employees)
        EmpFitnessDetail fitness = fitnessDetailRepository.findByEmployee_EmpNo(employee.getEmpNo())
                .orElse(null);

        // If not found, create new
        if (fitness == null) {
            fitness = EmpFitnessDetail.builder().employee(employee).build();
        }

        // Map fields
        if (dto.getHeight() != null) {
            fitness.setHeight(dto.getHeight());
        }
        if (dto.getWeight() != null) {
            fitness.setWeight(dto.getWeight());
        }
        if (dto.getIdMark1() != null) {
            fitness.setIdMark1(dto.getIdMark1());
        }
        if (dto.getIdMark2() != null) {
            fitness.setIdMark2(dto.getIdMark2());
        }

        boolean isDraft = employee.getStatus() == null || employee.getStatus().equals("DRAFT");
        if (isDraft) {
            // Keep empty block or other draft-only logic if any
        }
        if (dto.getPhysicalChallenge() != null) {
            fitness.setPhysicalChallenge(dto.getPhysicalChallenge());
        } else {
            fitness.setPhysicalChallenge(false);
        }

        // Handle blood group
        if (dto.getBloodGroupId() != null) {
            fitness.setBloodGroup(getLookupByCategory(dto.getBloodGroupId(), "BLOOD", "bloodGroup"));
        } else if (dto.getBloodGroup() != null) {
            lookupRepository.findByCategoryCodeAndLookupValue("BLOOD", dto.getBloodGroup())
                    .ifPresent(fitness::setBloodGroup);
        }

        // Handle handicap category
        if (dto.getHandicapCatId() != null) {
            fitness.setHandicapCategory(getLookupByCategory(dto.getHandicapCatId(), "HANDICAP", "handicapCategory"));
        } else if (dto.getHandicapCategory() != null) {
            lookupRepository.findByCategoryCodeAndLookupValue("HANDICAP", dto.getHandicapCategory())
                    .ifPresent(fitness::setHandicapCategory);
        }

        fitnessDetailRepository.save(fitness);
    }

    /**
     * Save fitness detail from just a blood group string (backward compatibility).
     */
    @Transactional
    public void saveFitnessDetailFromBloodGroup(EmpMaster employee, String bloodGroup) {
        if (bloodGroup == null) {
            return;
        }

        EmpFitnessDetail fitness = fitnessDetailRepository.findByEmployee_EmpNo(employee.getEmpNo())
                .orElseGet(() -> EmpFitnessDetail.builder().employee(employee).build());

        lookupRepository.findByCategoryCodeAndLookupValue("BLOOD", bloodGroup)
                .ifPresent(fitness::setBloodGroup);
        fitness.setPhysicalChallenge(false);

        fitnessDetailRepository.save(fitness);
    }

    /** Removes the employee's fitness row; the cascade from EmpMaster that used to do this is gone. */
    @Transactional
    public void deleteFor(String empNo) {
        fitnessDetailRepository.deleteByEmployee_EmpNo(empNo);
    }

    /** The employee's fitness row, or null. Read here because EmpMaster no longer carries it. */
    @Transactional(readOnly = true)
    public EmpFitnessDetail findFor(String empNo) {
        return fitnessDetailRepository.findByEmployee_EmpNo(empNo).orElse(null);
    }

    /**
     * Build FitnessResponse from entity using MapStruct.
     */
    public FitnessResponse buildFitnessResponse(EmpFitnessDetail fitness) {
        if (fitness == null) {
            return null;
        }
        return fitnessMapper.toResponse(fitness);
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
