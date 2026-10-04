package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.JobDetailDTO;
import com.jeevantech.payroll.dto.response.employee.JobResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.employee.EmpReportingManager;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.exception.EmployeeNotFoundException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.mapper.employee.JobMapper;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Service for managing employee job details.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeJobService {

    private final MasterCommonLookupRepository lookupRepository;
    private final MasterBranchRepository branchRepository;
    private final MasterSalaryCategoryRepository salaryCategoryRepository;
    private final EmpMasterRepository empMasterRepository;
    private final EmpJobDetailRepository jobDetailRepository;
    private final EmpSalaryAssignmentRepository salaryAssignmentRepository;
    private final JobMapper jobMapper;

    /**
     * Save or update job details for an employee.
     */
    @Transactional
    public void saveJobDetail(EmpMaster employee, JobDetailDTO dto) {
        if (dto == null) {
            return;
        }

        // First try to get from employee object
        EmpJobDetail job = employee.getJobDetail();

        // If not found on employee, check database (for updates of existing employees)
        if (job == null) {
            job = jobDetailRepository.findByEmployee_EmpNo(employee.getEmpNo())
                    .orElse(null);
        }

        // If still not found, create new
        if (job == null) {
            job = EmpJobDetail.builder().employee(employee).build();
        }

        // Map basic fields
        if (dto.getDateOfJoining() != null) {
            job.setDateOfJoining(dto.getDateOfJoining());
        }
        // Handle week-off day (resolved from WEEK_OFF lookup, same pattern as designation/department)
        if (dto.getWeekOffDayId() != null) {
            MasterCommonLookup lookup = getLookupByCategory(dto.getWeekOffDayId(), "WEEK_OFF", "weekOffDay");
            job.setWeekOffDay(lookup.getLookupValue());
        }
        boolean salaryLocked = false;
        try {
            salaryLocked = salaryAssignmentRepository.existsByEmployee_EmpNoAndStatusInAndEffectiveToIsNull(
                    employee.getEmpNo(), java.util.Arrays.asList("ACTIVE", "PENDING_APPROVAL"));
        } catch (Exception e) {
            log.warn("Could not check salary assignment lock for emp {}: {} — defaulting to unlocked", employee.getEmpNo(), e.getMessage());
        }
        if (!salaryLocked) {
            if (dto.getCtc() != null) {
                job.setCtc(dto.getCtc());
            }
            if (dto.getBasicSalary() != null) {
                job.setBasicSalary(dto.getBasicSalary());
            }
        }

        // Handle category
        if (dto.getCategoryId() != null) {
            job.setCategory(getLookupByCategory(dto.getCategoryId(), "CATEGORY", "category"));
        } else if (dto.getCategory() != null) {
            lookupRepository.findByCategoryCodeAndLookupValue("CATEGORY", dto.getCategory())
                    .ifPresent(job::setCategory);
        }

        // Handle division
        if (dto.getDivisionId() != null) {
            job.setDivision(getLookupByCategory(dto.getDivisionId(), "DIV", "division"));
        } else if (dto.getDivision() != null && !dto.getDivision().isEmpty()) {
            lookupRepository.findByCategoryCodeAndLookupValue("DIV", dto.getDivision())
                    .ifPresent(job::setDivision);
        }

        // Handle department
        if (dto.getDepartmentId() != null) {
            job.setDepartment(getLookupByCategory(dto.getDepartmentId(), "DEPT", "department"));
        } else if (dto.getDepartment() != null) {
            lookupRepository.findByCategoryCodeAndLookupValue("DEPT", dto.getDepartment())
                    .ifPresent(job::setDepartment);
        }

        // Handle designation
        if (dto.getDesignationId() != null) {
            job.setDesignation(getLookupByCategory(dto.getDesignationId(), "DESG", "designation"));
        } else if (dto.getDesignation() != null) {
            lookupRepository.findByCategoryCodeAndLookupValue("DESG", dto.getDesignation())
                    .ifPresent(job::setDesignation);
        }

        // Handle reporting managers in separate table
        updateReportingManagers(job, dto);

        // Handle branch assignment (TAMS integration)
        if (dto.getBranchId() != null) {
            MasterBranch branch = branchRepository.findById(dto.getBranchId())
                    .orElseThrow(() -> new ResourceNotFoundException("Branch", "id", dto.getBranchId()));
            job.setBranch(branch);
        } else if (dto.getBranch() != null) {
            MasterBranch branch = branchRepository.findByBranchNameIgnoreCase(dto.getBranch())
                    .orElseThrow(() -> new ResourceNotFoundException("Branch", "name", dto.getBranch()));
            job.setBranch(branch);
        }

        // Handle salary category (blocked when an open salary assignment exists — use salary module)
        if (!salaryLocked && dto.getSalaryCategoryId() != null) {
            java.util.Optional<com.jeevantech.payroll.entity.master.MasterSalaryCategory> catOpt = salaryCategoryRepository.findById(dto.getSalaryCategoryId());
            if (catOpt.isPresent()) {
                job.setSalaryCategory(catOpt.get());
            }
        }

        // Handle accommodation
        if (dto.getAccommodationId() != null) {
            job.setAccommodation(getLookupByCategory(dto.getAccommodationId(), "ACCOMMODATION", "accommodation"));
        }

        employee.setJobDetail(job);
    }

    /**
     * Build JobResponse from entity using MapStruct.
     */
    public JobResponse buildJobResponse(EmpJobDetail job) {
        if (job == null) {
            return null;
        }
        return jobMapper.toResponse(job);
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

    private void updateReportingManagers(EmpJobDetail job, JobDetailDTO dto) {
        // No manager fields in the request means "leave managers as they are". Only an explicit
        // (possibly empty) list or reportsNo values may change them - otherwise saving an unrelated
        // job field wipes every reporting manager.
        boolean managersSupplied = dto.getReportsNos() != null
                || dto.getReportsNo() != null || dto.getReportsNo2() != null || dto.getReportsNo3() != null
                || dto.getReportsNo4() != null || dto.getReportsNo5() != null;
        if (!managersSupplied) {
            return;
        }
        if (job.getReportingManagers() == null) {
            job.setReportingManagers(new java.util.ArrayList<>());
        }

        java.util.List<String> managerIds = new java.util.ArrayList<>();
        if (dto.getReportsNo() != null)
            managerIds.add(dto.getReportsNo());
        if (dto.getReportsNo2() != null)
            managerIds.add(dto.getReportsNo2());
        if (dto.getReportsNo3() != null)
            managerIds.add(dto.getReportsNo3());
        if (dto.getReportsNo4() != null)
            managerIds.add(dto.getReportsNo4());
        if (dto.getReportsNo5() != null)
            managerIds.add(dto.getReportsNo5());

        // Also handle the list if provided from frontend
        if (dto.getReportsNos() != null) {
            for (String rid : dto.getReportsNos()) {
                if (!managerIds.contains(rid)) {
                    managerIds.add(rid);
                }
            }
        }
        
        managerIds.removeIf(id -> id == null || id.isBlank());

        java.util.List<EmpReportingManager> currentList = job.getReportingManagers();
        
        // Remove those that are no longer managers
        currentList.removeIf(rm -> !managerIds.contains(rm.getManager().getEmpNo()));

        // Update existing or add new
        for (int i = 0; i < managerIds.size(); i++) {
            String empNo = managerIds.get(i);
            int priority = i + 1;
            
            EmpReportingManager existing = currentList.stream()
                    .filter(rm -> rm.getManager().getEmpNo().equals(empNo))
                    .findFirst()
                    .orElse(null);
                    
            if (existing != null) {
                existing.setPriority(priority);
            } else {
                EmpMaster manager = resolveManager(empNo);
                if (manager != null) {
                    EmpReportingManager rm = EmpReportingManager.builder()
                            .jobDetail(job)
                            .empNo(job.getEmployee().getEmpNo())
                            .manager(manager)
                            .priority(priority)
                            .build();
                    currentList.add(rm);
                }
            }
        }
    }

    private EmpMaster resolveManager(String empNo) {
        if (empNo == null || empNo.isBlank()) {
            return null;
        }
        return empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));
    }
}
