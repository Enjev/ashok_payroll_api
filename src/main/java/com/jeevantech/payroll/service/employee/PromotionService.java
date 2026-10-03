package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.PromotionRequestDTO;
import com.jeevantech.payroll.dto.response.employee.PromotionResponseDTO;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.employee.EmpPromotion;
import com.jeevantech.payroll.entity.employee.EmpReportingManager;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.exception.EmployeeNotFoundException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpPromotionRepository;
import com.jeevantech.payroll.repository.employee.EmpReportingManagerRepository;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PromotionService {

    private final EmpPromotionRepository promotionRepository;
    private final EmpJobDetailRepository jobDetailRepository;
    private final EmpMasterRepository empMasterRepository;
    private final EmpReportingManagerRepository reportingManagerRepository;
    private final MasterCommonLookupRepository lookupRepository;
    private final MasterSalaryCategoryRepository salaryCategoryRepository;

    @Transactional
    public void createPromotion(PromotionRequestDTO request) {
        EmpMaster employee = empMasterRepository.findById(request.getEmpNo())
                .orElseThrow(() -> new EmployeeNotFoundException(request.getEmpNo(), "empNo"));

        EmpJobDetail currentJobDetail = jobDetailRepository.findByEmployee_EmpNo(request.getEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("JobDetail", "empNo", request.getEmpNo()));

        // 1. Create Promotion History Record (Snapshot)
        EmpPromotion promotion = EmpPromotion.builder()
                .employee(employee)
                .effectiveDate(request.getEffectiveDate())
                .promotionType(request.getPromotionType())
                .status("APPROVED") // Defaulting to APPROVED as per current workflow
                .oldDepartment(currentJobDetail.getDepartment())
                .oldDesignation(currentJobDetail.getDesignation())
                .oldDivision(currentJobDetail.getDivision())
                .oldSalaryCategory(currentJobDetail.getSalaryCategory())
                .build();

        // Map New Values
        if (request.getNewDepartment() != null) {
            Integer deptId = request.getNewDepartment();
            MasterCommonLookup newDept = lookupRepository.findById(deptId)
                    .orElseThrow(() -> new ResourceNotFoundException("Lookup", "id", deptId));
            promotion.setNewDepartment(newDept);
            currentJobDetail.setDepartment(newDept);
        }

        if (request.getNewDesignation() != null) {
            Integer desigId = request.getNewDesignation();
            MasterCommonLookup newDesig = lookupRepository.findById(desigId)
                    .orElseThrow(() -> new ResourceNotFoundException("Lookup", "id", desigId));
            promotion.setNewDesignation(newDesig);
            currentJobDetail.setDesignation(newDesig);
        }

        if (request.getNewDivision() != null) {
            Integer divId = request.getNewDivision();
            MasterCommonLookup newDiv = lookupRepository.findById(divId)
                    .orElseThrow(() -> new ResourceNotFoundException("Lookup", "id", divId));
            promotion.setNewDivision(newDiv);
            currentJobDetail.setDivision(newDiv);
        }

        // Salary category is only relevant for WITH_SALARY promotions
        boolean isWithSalary = "WITH_SALARY".equals(request.getPromotionType());
        if (isWithSalary && request.getNewSalaryCategory() != null) {
            Integer catId = request.getNewSalaryCategory();
            MasterSalaryCategory newCat = salaryCategoryRepository.findById(catId)
                    .orElseThrow(() -> new ResourceNotFoundException("SalaryCategory", "id", catId));
            promotion.setNewSalaryCategory(newCat);
            // JobDetail's salary category will be synced when the Salary Increment is actually confirmed.
        }

        // 3. Update Reporting Managers
        if (request.getNewReportingManager() != null) {
            // Explicitly delete old managers and flush to DB BEFORE inserting new ones.
            // Using collection.clear() alone defers the DELETE, causing a unique constraint
            // violation when re-inserting the same manager.
            reportingManagerRepository.deleteByEmpNo(employee.getEmpNo());
            reportingManagerRepository.flush();
            // Also clear the in-memory collection so Hibernate doesn't re-insert stale entries
            currentJobDetail.getReportingManagers().clear();

            for (int i = 0; i < request.getNewReportingManager().size(); i++) {
                String managerEmpNo = request.getNewReportingManager().get(i);
                EmpMaster manager = empMasterRepository.findById(managerEmpNo)
                        .orElseThrow(() -> new EmployeeNotFoundException(managerEmpNo, "empNo"));

                EmpReportingManager rm = EmpReportingManager.builder()
                        .jobDetail(currentJobDetail)
                        .employee(employee)
                        .empNo(employee.getEmpNo())
                        .manager(manager)
                        .priority(i + 1)
                        .build();

                currentJobDetail.getReportingManagers().add(rm);
            }
        }

        // Save records
        promotionRepository.save(promotion);
        jobDetailRepository.save(currentJobDetail);
    }

    public List<PromotionResponseDTO> getPromotionHistory(String empNo) {
        List<EmpPromotion> promotions = promotionRepository.findByEmployeeEmpNoOrderByEffectiveDateDesc(empNo);
        return promotions.stream().map(this::mapToDTO).collect(Collectors.toList());
    }

    private PromotionResponseDTO mapToDTO(EmpPromotion entity) {
        PromotionResponseDTO dto = new PromotionResponseDTO();
        dto.setId(entity.getId());
        dto.setEmpNo(entity.getEmployee().getEmpNo());
        dto.setEffectiveDate(entity.getEffectiveDate());
        dto.setPromotionType(entity.getPromotionType());
        dto.setStatus(entity.getStatus());

        if (entity.getOldDepartment() != null) dto.setOldDepartmentName(entity.getOldDepartment().getLookupValue());
        if (entity.getNewDepartment() != null) dto.setNewDepartmentName(entity.getNewDepartment().getLookupValue());

        if (entity.getOldDesignation() != null) dto.setOldDesignationName(entity.getOldDesignation().getLookupValue());
        if (entity.getNewDesignation() != null) dto.setNewDesignationName(entity.getNewDesignation().getLookupValue());

        if (entity.getOldDivision() != null) dto.setOldDivisionName(entity.getOldDivision().getLookupValue());
        if (entity.getNewDivision() != null) dto.setNewDivisionName(entity.getNewDivision().getLookupValue());

        if (entity.getOldSalaryCategory() != null) dto.setOldSalaryCategoryName(entity.getOldSalaryCategory().getCategoryName());
        if (entity.getNewSalaryCategory() != null) dto.setNewSalaryCategoryName(entity.getNewSalaryCategory().getCategoryName());

        dto.setCreatedAt(entity.getCreatedDateTime() != null ? entity.getCreatedDateTime().toString() : null);
        return dto;
    }
}
