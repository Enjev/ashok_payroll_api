package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.ExitProcessRequest;
import com.jeevantech.payroll.dto.request.employee.ResignationApprovalRequest;
import com.jeevantech.payroll.dto.request.employee.ResignationWithdrawRequest;
import com.jeevantech.payroll.dto.response.employee.ResignationResponse;
import com.jeevantech.payroll.entity.employee.EmpExitDetail;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.exception.EmployeeNotFoundException;
import com.jeevantech.payroll.repository.employee.EmpExitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.service.storage.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeExitService {

    private final EmpExitDetailRepository empExitDetailRepository;
    private final EmpMasterRepository empMasterRepository;
    private final EmpJobDetailRepository empJobDetailRepository;
    private final FileStorageService fileStorageService;

    @Transactional
    public ResignationResponse initiateExitProcess(String empNo, ExitProcessRequest request) {
        log.info("Initiating exit process for employee: {}", empNo);

        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));

        List<EmpExitDetail> pendingResignations = empExitDetailRepository.findByEmployeeEmpNoAndStatus(empNo, "PENDING_APPROVAL");
        if (!pendingResignations.isEmpty()) {
            throw new RuntimeException("Employee already has a pending resignation request.");
        }

        EmpExitDetail exitDetail = new EmpExitDetail();

        exitDetail.setEmployee(employee);
        exitDetail.setLastWorkingDay(request.getLastWorkingDay());
        exitDetail.setReasonForExit(request.getReasonForExit());
        exitDetail.setOtherReason(request.getOtherReason());
        String email = request.getPersonalEmailAddress();
        exitDetail.setPersonalEmailAddress(email != null && !email.trim().isEmpty() ? email.trim() : null);
        exitDetail.setNotes(request.getNotes());
        exitDetail.setResignationLetterPath(request.getResignationLetter());
        exitDetail.setStatus("PENDING_APPROVAL");

        EmpExitDetail savedExitDetail = empExitDetailRepository.save(exitDetail);
        
        log.info("Exit process initiated successfully for employee: {}", empNo);
        return convertToResponse(savedExitDetail);
    }

    @Transactional
    public ResignationResponse approveResignation(Integer exitId, ResignationApprovalRequest request) {
        log.info("Approving resignation with ID: {}", exitId);

        EmpExitDetail exitDetail = empExitDetailRepository.findById(exitId)
                .orElseThrow(() -> new RuntimeException("Resignation not found with ID: " + exitId));

        if (!exitDetail.getStatus().equals("PENDING_APPROVAL")) {
            throw new RuntimeException("Resignation cannot be approved. Current status: " + exitDetail.getStatus());
        }

        String support = com.jeevantech.payroll.security.SecurityUtils.currentSupportSignature();
        String approverEmpNo = support != null ? null : com.jeevantech.payroll.security.ActingApprover.empNo(request.getApproverEmpNo());
        exitDetail.setStatus("APPROVED");
        exitDetail.setApproverEmpNo(approverEmpNo);
        exitDetail.setDecidedBySupport(support);
        exitDetail.setApproverRemarks(request.getApproverRemarks());
        exitDetail.setApprovalDate(LocalDate.now());

        EmpExitDetail savedExitDetail = empExitDetailRepository.save(exitDetail);

        // Auto-inactivate employee if last working day is today or in the past
        if (!exitDetail.getLastWorkingDay().isAfter(LocalDate.now())) {
            EmpMaster emp = savedExitDetail.getEmployee();
            emp.setStatus("INACTIVE");
            empMasterRepository.save(emp);
            log.info("Employee {} auto-inactivated: last working day {} is today or in the past",
                    emp.getEmpNo(), exitDetail.getLastWorkingDay());
        }

        log.info("Resignation approved successfully for employee: {}", savedExitDetail.getEmployee().getEmpNo());
        return convertToResponse(savedExitDetail);
    }

    /**
     * Cron safety-net: inactivates employees whose approved resignation has a
     * lastWorkingDay in the past but who are still marked ACTIVE.
     *
     * @return count of employees that were inactivated
     */
    @Transactional
    public int inactivateOverdueResignedEmployees() {
        LocalDate today = LocalDate.now();
        log.info("Checking for approved resignations with past last working day (before {})", today);

        List<EmpExitDetail> overdueExits = empExitDetailRepository
                .findApprovedResignationsWithPastLastWorkingDay(today);

        int count = 0;
        for (EmpExitDetail exitDetail : overdueExits) {
            EmpMaster emp = exitDetail.getEmployee();
            if ("ACTIVE".equals(emp.getStatus())) {
                emp.setStatus("INACTIVE");
                empMasterRepository.save(emp);
                count++;
                log.info("Employee {} auto-inactivated by cron: approved resignation with last working day {}",
                        emp.getEmpNo(), exitDetail.getLastWorkingDay());
            }
        }

        log.info("Resignation inactivation cron finished: {} employees inactivated", count);
        return count;
    }

    @Transactional
    public ResignationResponse rejectResignation(Integer exitId, ResignationApprovalRequest request) {
        log.info("Rejecting resignation with ID: {}", exitId);

        EmpExitDetail exitDetail = empExitDetailRepository.findById(exitId)
                .orElseThrow(() -> new RuntimeException("Resignation not found with ID: " + exitId));

        if (!exitDetail.getStatus().equals("PENDING_APPROVAL")) {
            throw new RuntimeException("Resignation cannot be rejected. Current status: " + exitDetail.getStatus());
        }

        String support = com.jeevantech.payroll.security.SecurityUtils.currentSupportSignature();
        String approverEmpNo = support != null ? null : com.jeevantech.payroll.security.ActingApprover.empNo(request.getApproverEmpNo());
        exitDetail.setStatus("REJECTED");
        exitDetail.setApproverEmpNo(approverEmpNo);
        exitDetail.setDecidedBySupport(support);
        exitDetail.setApproverRemarks(request.getApproverRemarks());
        exitDetail.setApprovalDate(LocalDate.now());

        EmpExitDetail savedExitDetail = empExitDetailRepository.save(exitDetail);
        
        log.info("Resignation rejected successfully for employee: {}", savedExitDetail.getEmployee().getEmpNo());
        return convertToResponse(savedExitDetail);
    }

    @Transactional
    public ResignationResponse withdrawResignation(Integer exitId, ResignationWithdrawRequest request) {
        log.info("Withdrawing resignation with ID: {} requested by employee: {}", exitId, request.getEmpNo());

        EmpExitDetail exitDetail = empExitDetailRepository.findById(exitId)
                .orElseThrow(() -> new RuntimeException("Resignation not found with ID: " + exitId));

        // Verify the employee requesting withdrawal is the same employee who submitted the resignation
        if (!exitDetail.getEmployee().getEmpNo().equals(request.getEmpNo())) {
            throw new RuntimeException("Employee " + request.getEmpNo() + " is not authorized to withdraw this resignation");
        }

        if (!exitDetail.getStatus().equals("PENDING_APPROVAL")) {
            throw new RuntimeException("Resignation cannot be withdrawn. Current status: " + exitDetail.getStatus() + 
                    ". Only pending resignations can be withdrawn.");
        }

        exitDetail.setStatus("WITHDRAWN");
        exitDetail.setApproverRemarks(request.getWithdrawalReason() != null ? request.getWithdrawalReason() : "Employee requested withdrawal");
        exitDetail.setApprovalDate(LocalDate.now());

        EmpExitDetail savedExitDetail = empExitDetailRepository.save(exitDetail);
        
        log.info("Resignation withdrawn successfully for employee: {}", savedExitDetail.getEmployee().getEmpNo());
        return convertToResponse(savedExitDetail);
    }

    @Transactional(readOnly = true)
    public List<ResignationResponse> getPendingResignationsForApprover(String approverEmpNo) {
        log.info("Fetching pending resignations for approver: {}", approverEmpNo);

        List<EmpExitDetail> pendingResignations;
        if (com.jeevantech.payroll.security.SecurityUtils.currentSupportSignature() != null) {
            pendingResignations = empExitDetailRepository.findAllByStatus("PENDING_APPROVAL");
        } else {
            empMasterRepository.findById(approverEmpNo)
                    .orElseThrow(() -> new EmployeeNotFoundException(approverEmpNo, "emp_no"));
            pendingResignations = empExitDetailRepository.findPendingResignationsByApprover(approverEmpNo, "PENDING_APPROVAL");
        }

        log.info("Found {} pending resignations for approver: {}", pendingResignations.size(), approverEmpNo);
        return pendingResignations.stream()
                .map(this::convertToResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<ResignationResponse> getResignationsByEmployee(String empNo) {
        log.info("Fetching all resignations for employee: {}", empNo);

        List<EmpExitDetail> resignations = empExitDetailRepository.findByEmployeeEmpNoOrderByIdDesc(empNo);
        
        return resignations.stream()
                .map(this::convertToResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public ResignationResponse getResignationDetails(Integer exitId) {
        log.info("Fetching resignation details for ID: {}", exitId);

        EmpExitDetail exitDetail = empExitDetailRepository.findById(exitId)
                .orElseThrow(() -> new RuntimeException("Resignation not found with ID: " + exitId));

        return convertToResponse(exitDetail);
    }

    /** Owner empNo of an exit record (null when it does not exist); used by @PreAuthorize ownership checks. */
    @Transactional(readOnly = true)
    public String empNoOfExit(Integer exitId) {
        if (exitId == null) {
            return null;
        }
        return empExitDetailRepository.findById(exitId)
                .map(e -> e.getEmployee() != null ? e.getEmployee().getEmpNo() : null)
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public List<ResignationResponse> getAllResignationsByStatus(String status) {
        log.info("Fetching all resignations with status: {}", status);

        List<EmpExitDetail> resignations = empExitDetailRepository.findByStatus(status);
        
        return resignations.stream()
                .map(this::convertToResponse)
                .collect(Collectors.toList());
    }

    private ResignationResponse convertToResponse(EmpExitDetail exitDetail) {
        EmpMaster employee = exitDetail.getEmployee();
        EmpJobDetail jobDetail = employee != null && employee.getJobDetail() != null
                ? employee.getJobDetail()
                : (employee != null ? empJobDetailRepository.findByEmployee_EmpNo(employee.getEmpNo()).orElse(null) : null);

        String designationName = "-";
        Integer designationId = null;
        String departmentName = "-";
        Integer departmentId = null;
        String branchName = "-";
        Integer branchId = null;
        String divisionName = "-";
        Integer divisionId = null;
        String salaryCategoryName = "-";
        Integer salaryCategoryId = null;
        String accommodationName = "-";
        Integer accommodationId = null;
        String gender = employee != null ? employee.getGender() : null;
        
        if (jobDetail != null) {
            if (jobDetail.getDesignation() != null) {
                designationName = jobDetail.getDesignation().getLookupValue();
                designationId = jobDetail.getDesignation().getLookupId();
            }
            if (jobDetail.getDepartment() != null) {
                departmentName = jobDetail.getDepartment().getLookupValue();
                departmentId = jobDetail.getDepartment().getLookupId();
            }
            if (jobDetail.getBranch() != null) {
                branchName = jobDetail.getBranch().getBranchName();
                branchId = jobDetail.getBranch().getBranchId();
            }
            if (jobDetail.getDivision() != null) {
                divisionName = jobDetail.getDivision().getLookupValue();
                divisionId = jobDetail.getDivision().getLookupId();
            }
            if (jobDetail.getSalaryCategory() != null) {
                salaryCategoryName = jobDetail.getSalaryCategory().getCategoryName();
                salaryCategoryId = jobDetail.getSalaryCategory().getId();
            }
            if (jobDetail.getAccommodation() != null) {
                accommodationName = jobDetail.getAccommodation().getLookupValue();
                accommodationId = jobDetail.getAccommodation().getLookupId();
            }
        }

        return ResignationResponse.builder()
                .id(exitDetail.getId())
                .empNo(employee != null ? employee.getEmpNo() : "")
                .employeeName(employee != null ? (employee.getFirstName() + " " + (employee.getLastName() != null ? employee.getLastName() : "")).trim() : "")
                .designation(designationName)
                .designationId(designationId)
                .department(departmentName)
                .departmentId(departmentId)
                .branch(branchName)
                .branchId(branchId)
                .division(divisionName)
                .divisionId(divisionId)
                .salaryCategory(salaryCategoryName)
                .salaryCategoryId(salaryCategoryId)
                .accommodation(accommodationName)
                .accommodationId(accommodationId)
                .gender(gender)
                .lastWorkingDay(exitDetail.getLastWorkingDay())
                .reasonForExit(exitDetail.getReasonForExit())
                .otherReason(exitDetail.getOtherReason())
                .personalEmailAddress(exitDetail.getPersonalEmailAddress())
                .notes(exitDetail.getNotes())
                .resignationLetter(fileStorageService.toPresignedUrl(exitDetail.getResignationLetterPath()))
                .status(exitDetail.getStatus())
                .approverEmpNo(exitDetail.getApproverEmpNo())
                .approverName(exitDetail.getDecidedBySupport())
                .approverRemarks(exitDetail.getApproverRemarks())
                .approvalDate(exitDetail.getApprovalDate())
                .createdAt(exitDetail.getCreatedDateTime())
                .updatedAt(exitDetail.getUpdatedDateTime())
                .build();
    }
}
