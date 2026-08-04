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

    /**
     * Save or update benefit details for an employee.
     */
    @Transactional
    public void saveBenefitDetail(EmpMaster employee, BenefitDetailDTO dto) {
        if (dto == null) {
            return;
        }

        // First try to get from employee object
        EmpBenefitDetail benefit = employee.getBenefitDetail();
        
        // If not found on employee, check database (for updates of existing employees)
        if (benefit == null) {
            benefit = benefitDetailRepository.findByEmployee_EmpNo(employee.getEmpNo())
                    .orElse(null);
        }
        
        // If still not found, create new
        if (benefit == null) {
            benefit = EmpBenefitDetail.builder().employee(employee).build();
        }

        // Map fields
        if (dto.getIsPf() != null) {
            benefit.setIsPf(dto.getIsPf());
        }
        if (dto.getIsEsi() != null) {
            benefit.setIsEsi(dto.getIsEsi());
        }
        if (dto.getVolPfPct() != null) {
            benefit.setVolPfPct(dto.getVolPfPct());
        }
        if (dto.getIsTravel() != null) {
            benefit.setIsTravel(dto.getIsTravel());
        }
        if (dto.getIsFood() != null) {
            benefit.setIsFood(dto.getIsFood());
        }
        if (dto.getIsResidence() != null) {
            benefit.setIsResidence(dto.getIsResidence());
        }
        boolean isDraft = employee.getStatus() == null || employee.getStatus().equals("DRAFT");
        if (isDraft) {
            if (dto.getPfNo() != null) {
                benefit.setPfNo(dto.getPfNo());
            }
            if (dto.getUanNo() != null) {
                benefit.setUanNo(dto.getUanNo());
            }
        }
        if (dto.getEsiNo() != null) {
            benefit.setEsiNo(dto.getEsiNo());
        }

        employee.setBenefitDetail(benefit);
    }

    /**
     * Build BenefitResponse from entity using MapStruct.
     */
    public BenefitResponse buildBenefitResponse(EmpBenefitDetail benefit) {
        if (benefit == null) {
            return null;
        }
        return benefitMapper.toResponse(benefit);
    }
}
