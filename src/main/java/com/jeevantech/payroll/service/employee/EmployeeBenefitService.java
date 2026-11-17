package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.BenefitDetailDTO;
import com.jeevantech.payroll.dto.response.employee.BenefitResponse;
import com.jeevantech.payroll.entity.employee.EmpBenefitDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.mapper.employee.BenefitMapper;
import com.jeevantech.payroll.repository.employee.EmpBenefitDetailRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service for managing employee benefit details (PF, ESI, etc.).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeBenefitService {

    private final BenefitMapper benefitMapper;
    private final EmpBenefitDetailRepository benefitDetailRepository;
    private final com.jeevantech.payroll.repository.employee.EmpTravelDeductionAssignmentRepository travelAssignmentRepository;
    private final com.jeevantech.payroll.repository.master.MasterFoodDeductionRepository foodDeductionRepository;

    /** Travel / Food / Residence as payroll actually sees them today (read only, never stored). */
    public record DerivedFlags(boolean travel, boolean food, boolean residence) {
    }

    /**
     * Travel: an ACTIVE travel deduction assignment on a live rule covers today.
     * Food: the employee's salary category has an active food rule that matches their accommodation.
     * Residence: the employee has an accommodation set.
     */
    @Transactional(readOnly = true)
    public DerivedFlags deriveFlags(EmpMaster employee, java.time.LocalDate today) {
        if (employee == null) {
            return new DerivedFlags(false, false, false);
        }
        var job = employee.getJobDetail();
        Integer accomId = job != null && job.getAccommodation() != null ? job.getAccommodation().getLookupId() : null;
        boolean travel = employee.getEmpNo() != null && travelAssignmentRepository.existsCoveringDate(employee.getEmpNo(), today);
        boolean food = false;
        if (job != null && job.getSalaryCategory() != null) {
            var rules = foodDeductionRepository.findBySalaryCategoryIdAndStatus(job.getSalaryCategory().getId(), 1);
            food = com.jeevantech.payroll.service.salary.FoodDeductionRules.select(rules, accomId) != null;
        }
        return new DerivedFlags(travel, food, accomId != null);
    }

    /**
     * Save or update benefit details for an employee.
     */
    @Transactional
    public void saveBenefitDetail(EmpMaster employee, BenefitDetailDTO dto) {
        if (dto == null) {
            return;
        }

        // Existing row for this employee, if any (updates of existing employees)
        EmpBenefitDetail benefit = benefitDetailRepository.findByEmployee_EmpNo(employee.getEmpNo())
                .orElse(null);

        // If not found, create new
        if (benefit == null) {
            benefit = EmpBenefitDetail.builder().employee(employee).build();
        }

        // Map fields
        // The dates travel with their flag: when a client sends the flag it also sends the dates,
        // and an empty date clears an earlier one (that is how "covered from the start" is restored).
        if (dto.getIsPf() != null) {
            requireOrdered("PF", dto.getPfEffectiveFrom(), dto.getPfEffectiveTo());
            benefit.setIsPf(dto.getIsPf());
            benefit.setPfEffectiveFrom(dto.getPfEffectiveFrom());
            benefit.setPfEffectiveTo(dto.getPfEffectiveTo());
        }
        if (dto.getIsEsi() != null) {
            requireOrdered("ESI", dto.getEsiEffectiveFrom(), dto.getEsiEffectiveTo());
            benefit.setIsEsi(dto.getIsEsi());
            benefit.setEsiEffectiveFrom(dto.getEsiEffectiveFrom());
            benefit.setEsiEffectiveTo(dto.getEsiEffectiveTo());
        }
        if (dto.getVolPfPct() != null) {
            benefit.setVolPfPct(dto.getVolPfPct());
        }
        // isTravel / isFood / isResidence are no longer editable: payroll uses the travel deduction
        // assignments, the food rule and the employee's accommodation. Incoming values are ignored and the
        // old columns are left untouched; the view shows the derived values instead (see deriveFlags).
        if (dto.getPfNo() != null) {
            benefit.setPfNo(dto.getPfNo());
        }
        if (dto.getUanNo() != null) {
            benefit.setUanNo(dto.getUanNo());
        }
        if (dto.getEsiNo() != null) {
            benefit.setEsiNo(dto.getEsiNo());
        }
        if (dto.getUhIdNo() != null) {
            benefit.setUhIdNo(dto.getUhIdNo());
        }
        // Statutory documents. Deliberately not cleared when the matching benefit is
        // switched off — toggling PF/ESI off and on again should not lose an uploaded
        // filing. Pass an empty string to remove one explicitly.
        if (dto.getEpfForm2Doc() != null) {
            benefit.setEpfForm2Doc(dto.getEpfForm2Doc().isBlank() ? null : dto.getEpfForm2Doc());
        }
        if (dto.getEsicPehchanDoc() != null) {
            benefit.setEsicPehchanDoc(dto.getEsicPehchanDoc().isBlank() ? null : dto.getEsicPehchanDoc());
        }

        benefitDetailRepository.save(benefit);
    }

    private static void requireOrdered(String benefit, java.time.LocalDate from, java.time.LocalDate to) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                    benefit + " end date cannot be before its start date.");
        }
    }

    /** Removes the employee's benefit row; the cascade from EmpMaster that used to do this is gone. */
    @Transactional
    public void deleteFor(String empNo) {
        benefitDetailRepository.deleteByEmployee_EmpNo(empNo);
    }

    /** The employee's benefit row, or null. Read here because EmpMaster no longer carries it. */
    @Transactional(readOnly = true)
    public EmpBenefitDetail findFor(String empNo) {
        return benefitDetailRepository.findByEmployee_EmpNo(empNo).orElse(null);
    }

    /**
     * Build BenefitResponse from entity using MapStruct.
     */
    public BenefitResponse buildBenefitResponse(EmpBenefitDetail benefit) {
        if (benefit == null) {
            return null;
        }
        BenefitResponse response = benefitMapper.toResponse(benefit);
        if (response != null && benefit.getEmployee() != null) {
            DerivedFlags flags = deriveFlags(benefit.getEmployee(), java.time.LocalDate.now());
            response.setIsTravel(flags.travel());
            response.setIsFood(flags.food());
            response.setIsResidence(flags.residence());
        }
        return response;
    }
}
