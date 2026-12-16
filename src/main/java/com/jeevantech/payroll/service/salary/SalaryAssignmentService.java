package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.request.salary.SalaryAssignmentCreateRequest;
import com.jeevantech.payroll.dto.request.salary.SalaryAssignmentUpdateRequest;
import com.jeevantech.payroll.dto.request.salary.SalaryAssignmentVariableRequest;
import com.jeevantech.payroll.dto.request.salary.SalaryAssignmentRejectRequest;
import com.jeevantech.payroll.dto.response.salary.SalaryAssignmentResponse;
import com.jeevantech.payroll.dto.response.salary.SalaryAssignmentVariableResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import com.jeevantech.payroll.repository.master.MasterVariableRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.security.SecurityUtils;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.EntityManager;
import org.hibernate.envers.AuditReader;
import org.hibernate.envers.AuditReaderFactory;
import org.hibernate.envers.query.AuditEntity;
import org.hibernate.envers.RevisionType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class SalaryAssignmentService {

    private final com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard prerequisiteGuard;
    private final EmpSalaryAssignmentRepository assignmentRepository;
    private final EmpMasterRepository empMasterRepository;
    private final MasterSalaryCategoryRepository salaryCategoryRepository;
    private final MasterVariableRepository variableRepository;
    private final EmpJobDetailRepository jobDetailRepository;
    private final EntityManager entityManager;

    @Transactional(readOnly = true)
    public Page<SalaryAssignmentResponse> list(String empNo, String status, Long branchId, Pageable pageable) {
        Specification<EmpSalaryAssignment> spec = (root, q, cb) -> {
            List<Predicate> p = new ArrayList<>();
            jakarta.persistence.criteria.Join<?, ?> emp = root.join("employee", jakarta.persistence.criteria.JoinType.LEFT);
            if (empNo != null && !empNo.isBlank()) {
                p.add(cb.equal(emp.get("empNo"), empNo.trim()));
            }
            if (branchId != null) {
                jakarta.persistence.criteria.Join<?, ?> jobDetail = emp.join("jobDetail", jakarta.persistence.criteria.JoinType.LEFT);
                jakarta.persistence.criteria.Join<?, ?> branch = jobDetail.join("branch", jakarta.persistence.criteria.JoinType.LEFT);
                p.add(cb.equal(branch.get("id"), branchId));
            }
            if (status != null && !status.isBlank()) {
                p.add(cb.equal(root.get("status"), status.trim()));
            }
            return p.isEmpty() ? cb.conjunction() : cb.and(p.toArray(new Predicate[0]));
        };
        return assignmentRepository.findAll(spec, pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public Optional<SalaryAssignmentResponse> getCurrent(String empNo) {
        // 1. Return active assignment if present
        Optional<EmpSalaryAssignment> active = assignmentRepository
                .findFirstByEmployee_EmpNoAndStatusAndEffectiveToIsNull(empNo, "ACTIVE");
        if (active.isPresent()) {
            return active.map(this::toResponse);
        }

        // 2. Return pending assignment if awaiting approval
        Optional<EmpSalaryAssignment> pending = assignmentRepository
                .findFirstByEmployee_EmpNoAndStatusAndEffectiveToIsNull(empNo, "PENDING_APPROVAL");
        if (pending.isPresent()) {
            return pending.map(this::toResponse);
        }

        // 3. Fallback to most recent assignment of any status
        List<EmpSalaryAssignment> history = assignmentRepository.findByEmployee_EmpNoOrderByEffectiveDateDesc(empNo);
        if (!history.isEmpty()) {
            return Optional.of(toResponse(history.get(0)));
        }

        return Optional.empty();
    }

    @Transactional(readOnly = true)
    public List<SalaryAssignmentResponse> history(String empNo) {
        return assignmentRepository.findByEmployee_EmpNoOrderByEffectiveDateDesc(empNo).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<java.util.Map<String, Object>> getAuditHistory(String empNo) {
        AuditReader reader = AuditReaderFactory.get(entityManager);
        @SuppressWarnings("unchecked")
        List<Object[]> results = reader.createQuery()
                .forRevisionsOfEntity(EmpSalaryAssignment.class, false, true)
                .add(AuditEntity.relatedId("employee").eq(empNo))
                .addOrder(AuditEntity.revisionNumber().desc())
                .getResultList();

        List<java.util.Map<String, Object>> auditLogs = new ArrayList<>();
        for (Object[] row : results) {
            EmpSalaryAssignment entity = (EmpSalaryAssignment) row[0];
            Object revisionEntity = row[1]; // Custom rev entity if any
            RevisionType revType = (RevisionType) row[2];

            java.util.Map<String, Object> log = new java.util.HashMap<>();
            log.put("revType", revType.name());
            log.put("assignmentId", entity.getId());
            log.put("totalSalary", entity.getBasicSalary());
            log.put("incrementAmount", entity.getIncrementAmount());
            log.put("effectiveDate", entity.getEffectiveDate());
            log.put("effectiveTo", entity.getEffectiveTo());
            log.put("status", entity.getStatus());
            log.put("approvedAt", entity.getApprovedAt());
            if (entity.getApprovedBy() != null) {
                log.put("approvedBy", entity.getApprovedBy().getEmpNo());
            }
            // Fetch rev info (timestamp, etc. usually in DefaultRevisionEntity)
            try {
                if (revisionEntity.getClass().getMethod("getRevisionDate") != null) {
                    java.util.Date revDate = (java.util.Date) revisionEntity.getClass().getMethod("getRevisionDate").invoke(revisionEntity);
                    log.put("revisionDate", revDate);
                }
            } catch (Exception e) {}

            auditLogs.add(log);
        }
        return auditLogs;
    }

    @Transactional
    public SalaryAssignmentResponse create(SalaryAssignmentCreateRequest req) {
        EmpMaster emp = empMasterRepository.findById(req.getEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", req.getEmpNo()));
        MasterSalaryCategory cat = salaryCategoryRepository.findById(req.getCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Salary category", "id", req.getCategoryId()));

        if (emp.getJobDetail() == null || emp.getJobDetail().getReportingManagers() == null || emp.getJobDetail().getReportingManagers().isEmpty()) {
            throw new ValidationException("Cannot submit assignment: Employee does not have a reporting manager assigned");
        }

        // Step 0: Cannot assign revision to an employee without an active salary assignment
        if (req.getIncrementAmount() != null && req.getIncrementAmount().compareTo(BigDecimal.ZERO) > 0) {
            boolean hasActive = assignmentRepository.findFirstByEmployee_EmpNoAndStatusAndEffectiveToIsNull(req.getEmpNo(), "ACTIVE").isPresent();
            if (!hasActive) {
                throw new ValidationException("Cannot assign a salary revision to an employee without an active salary assignment.");
            }
        }

        // Step 1: Validate variable assignments
        validateVariableAssignments(req.getVariableAssignments());

        // Step 2: Calculate CTC from sum of all variable amounts
        BigDecimal ctcAnnual = req.getVariableAssignments().stream()
                .map(SalaryAssignmentVariableRequest::getCalculatedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (ctcAnnual.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ValidationException("Total CTC must be greater than zero");
        }

        // Step 3: Use provided effective date or default to today
        LocalDate tempEffectiveDate = LocalDate.now();
        if (req.getEffectiveDate() != null && !req.getEffectiveDate().isBlank()) {
            tempEffectiveDate = LocalDate.parse(req.getEffectiveDate());
        }
        final LocalDate effectiveDate = tempEffectiveDate;
        
        // Step 4: Validate effective date doesn't overlap with history
        validateEffectiveWindow(req.getEmpNo(), effectiveDate, null);
        prerequisiteGuard.assertSalaryEffectiveAfterRuns(req.getEmpNo(), effectiveDate);

        // Step 6: Create and save assignment entity
        EmpSalaryAssignment entity = EmpSalaryAssignment.builder()
                .employee(emp)
                .salaryCategory(cat)
                .basicSalary(req.getBasicSalary())
                .incrementAmount(req.getIncrementAmount() != null ? req.getIncrementAmount() : BigDecimal.ZERO)
                .isPercentageMode(req.getIsPercentageMode() != null ? req.getIsPercentageMode() : true)
                .effectiveDate(effectiveDate)
                .effectiveTo(null)
                .status("PENDING_APPROVAL")
                .build();

        EmpSalaryAssignment saved = assignmentRepository.save(entity);
        
        // Step 7: Attach variables
        for (SalaryAssignmentVariableRequest line : req.getVariableAssignments()) {
            MasterVariable v = variableRepository.getReferenceById(line.getVariableId());
            
            java.math.BigDecimal calcAmount = line.getCalculatedAmount();
            com.jeevantech.payroll.entity.master.MasterSalaryStructure struct = cat.getSalaryStructures().stream()
                    .filter(s -> s.getVariable().getId().equals(v.getId()))
                    .findFirst().orElse(null);
            // Recompute from the category only when the value type is known; an empty type
            // (legacy rows) keeps the client amount instead of overwriting it as a flat rupee value.
            if (struct != null && struct.getValue() != null
                    && struct.getValueType() != null && !struct.getValueType().isBlank()) {
                if ("PERCENTAGE".equalsIgnoreCase(struct.getValueType())) {
                    calcAmount = req.getBasicSalary().multiply(struct.getValue()).divide(new java.math.BigDecimal("100"), java.math.RoundingMode.HALF_UP);
                } else {
                    calcAmount = struct.getValue();
                }
            }
            
            SalaryAssignmentVariable var = SalaryAssignmentVariable.builder()
                    .assignment(saved)
                    .variable(v)
                    .variableName(line.getVariableName())
                    .calculatedAmount(calcAmount)
                    .build();
            saved.getVariables().add(var);
        }
        saved = assignmentRepository.save(saved);
        
        return toResponse(saved);
    }

    @Transactional
    public SalaryAssignmentResponse update(Long id, SalaryAssignmentUpdateRequest req) {
        EmpSalaryAssignment entity = assignmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Salary assignment", "id", id));
        if (!"PENDING_APPROVAL".equals(entity.getStatus())) {
            throw new ValidationException("Can only update assignments in PENDING_APPROVAL status");
        }

        if (entity.getEmployee().getJobDetail() == null || entity.getEmployee().getJobDetail().getReportingManagers() == null || entity.getEmployee().getJobDetail().getReportingManagers().isEmpty()) {
            throw new ValidationException("Cannot update assignment: Employee does not have a reporting manager assigned");
        }
        
        if (req.getIncrementAmount() != null && req.getIncrementAmount().compareTo(BigDecimal.ZERO) > 0) {
            boolean hasActive = assignmentRepository.findFirstByEmployee_EmpNoAndStatusAndEffectiveToIsNull(entity.getEmployee().getEmpNo(), "ACTIVE").isPresent();
            if (!hasActive) {
                throw new ValidationException("Cannot assign a salary revision to an employee without an active salary assignment.");
            }
        }

        validateVariableAssignments(req.getVariableAssignments());
        BigDecimal ctcAnnual = req.getVariableAssignments().stream()
                .map(SalaryAssignmentVariableRequest::getCalculatedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (ctcAnnual.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ValidationException("Total CTC must be greater than zero");
        }

        MasterSalaryCategory cat = salaryCategoryRepository.findById(req.getSalaryCategoryId())
                .orElseThrow(() -> new ResourceNotFoundException("Salary category", "id", req.getSalaryCategoryId()));
        validateEffectiveWindow(entity.getEmployee().getEmpNo(), req.getEffectiveDate(), id);
        prerequisiteGuard.assertSalaryEffectiveAfterRuns(entity.getEmployee().getEmpNo(), req.getEffectiveDate());

        entity.setSalaryCategory(cat);
        entity.setEffectiveDate(req.getEffectiveDate());
        entity.setBasicSalary(req.getBasicSalary());
        entity.setIncrementAmount(req.getIncrementAmount() != null ? req.getIncrementAmount() : BigDecimal.ZERO);
        entity.setIsPercentageMode(req.getIsPercentageMode() != null ? req.getIsPercentageMode() : true);
        
        entity.getVariables().clear();
        for (SalaryAssignmentVariableRequest line : req.getVariableAssignments()) {
            MasterVariable v = variableRepository.getReferenceById(line.getVariableId());
            SalaryAssignmentVariable var = SalaryAssignmentVariable.builder()
                    .assignment(entity)
                    .variable(v)
                    .variableName(line.getVariableName())
                    .calculatedAmount(line.getCalculatedAmount())
                    .build();
            entity.getVariables().add(var);
        }

        EmpSalaryAssignment saved = assignmentRepository.save(entity);
        return toResponse(saved);
    }

    @Transactional
    public SalaryAssignmentResponse approve(Long id) {
        EmpSalaryAssignment entity = assignmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Salary assignment", "id", id));
        if (entity.getApprovedAt() != null) {
            return toResponse(entity);
        }
        // A run may have been made since this was raised.
        prerequisiteGuard.assertSalaryEffectiveAfterRuns(entity.getEmployee().getEmpNo(), entity.getEffectiveDate());
        // Same effective-from date as any other non-rejected salary of this employee: stop, ask for another date.
        boolean sameDateExists = assignmentRepository.findByEmployee_EmpNoOrderByEffectiveDateDesc(entity.getEmployee().getEmpNo()).stream()
                .anyMatch(other -> !Objects.equals(other.getId(), id)
                        && !"REJECTED".equals(other.getStatus())
                        && other.getEffectiveDate().equals(entity.getEffectiveDate()));
        if (sameDateExists) {
            throw new ValidationException("Effective from date (" + entity.getEffectiveDate() + ") already exists for another salary of this employee. Please choose another effective from date.");
        }
        assignmentRepository.findFirstByEmployee_EmpNoAndStatusAndEffectiveToIsNull(entity.getEmployee().getEmpNo(), "ACTIVE")
                .filter(other -> !Objects.equals(other.getId(), id))
                .ifPresent(open -> {
                    if (entity.getEffectiveDate().isBefore(open.getEffectiveDate()) || entity.getEffectiveDate().equals(open.getEffectiveDate())) {
                        throw new ValidationException("Cannot approve a salary assignment with an effective date on or before the current active assignment (" + open.getEffectiveDate() + ").");
                    }
                    open.setEffectiveTo(entity.getEffectiveDate().minusDays(1));
                    assignmentRepository.saveAndFlush(open);
                });
        SecurityUtils.currentEmpNo().map(empMasterRepository::getReferenceById).ifPresent(entity::setApprovedBy);
        entity.setApprovedBySupport(SecurityUtils.currentSupportSignature());
        entity.setApprovedAt(LocalDateTime.now());
        entity.setStatus("ACTIVE");
        EmpSalaryAssignment saved = assignmentRepository.save(entity);
        syncJobDetail(saved);
        return toResponse(saved);
    }

    @Transactional
    public SalaryAssignmentResponse reject(Long id, SalaryAssignmentRejectRequest req) {
        EmpSalaryAssignment entity = assignmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Salary assignment", "id", id));
        if (entity.getApprovedAt() != null || !"PENDING_APPROVAL".equals(entity.getStatus())) {
            throw new ValidationException("Cannot reject an assignment that is not pending");
        }
        
        SecurityUtils.currentEmpNo().map(empMasterRepository::getReferenceById).ifPresent(entity::setApprovedBy);
        entity.setApprovedBySupport(SecurityUtils.currentSupportSignature());
        entity.setApprovedAt(LocalDateTime.now());
        entity.setStatus("REJECTED");
        entity.setRejectionReason(req.getRejectionReason());
        
        EmpSalaryAssignment saved = assignmentRepository.save(entity);
        return toResponse(saved);
    }

    @Transactional
    public void delete(Long id) {
        EmpSalaryAssignment entity = assignmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Salary assignment", "id", id));
                
        // An approved salary that covered a month already run is part of that payroll's record.
        if (entity.getApprovedAt() != null && "ACTIVE".equals(entity.getStatus())) {
            prerequisiteGuard.assertNoRunBetween(entity.getEmployee().getEmpNo(), entity.getEffectiveDate(),
                    entity.getEffectiveTo(), "this salary assignment");
        }

        // Sync with job detail if we are deleting the current active assignment
        if (entity.getApprovedAt() != null && "ACTIVE".equals(entity.getStatus()) && entity.getEffectiveTo() == null) {
            EmpJobDetail job = jobDetailRepository.findByEmployee_EmpNo(entity.getEmployee().getEmpNo())
                    .orElse(null);
            if (job != null) {
                job.setCtc(null);
                job.setBasicSalary(null);
                job.setSalaryCategory(null);
                jobDetailRepository.save(job);
            }
        }
        
        assignmentRepository.delete(entity);
    }

    private void validateEffectiveWindow(String empNo, LocalDate effectiveDate, Long excludeId) {
        List<EmpSalaryAssignment> history = assignmentRepository.findByEmployee_EmpNoOrderByEffectiveDateDesc(empNo);
        for (EmpSalaryAssignment row : history) {
            if (excludeId != null && excludeId.equals(row.getId())) {
                continue;
            }

            if (row.getEffectiveDate().equals(effectiveDate) && !"REJECTED".equals(row.getStatus())) {
                throw new ValidationException("Effective from date (" + effectiveDate + ") already exists for another salary of this employee. Please choose another effective from date.");
            }
            if ("REJECTED".equals(row.getStatus()) || "PENDING_APPROVAL".equals(row.getStatus())) {
                continue;
            }
            if (row.getEffectiveTo() == null) {
                if ("ACTIVE".equals(row.getStatus())) {
                    if (effectiveDate.isBefore(row.getEffectiveDate())) {
                        throw new ValidationException("Effective date cannot be before the current active salary assignment's effective date (" + row.getEffectiveDate() + ").");
                    }
                }
                continue;
            }
            if (!effectiveDate.isBefore(row.getEffectiveDate()) && !effectiveDate.isAfter(row.getEffectiveTo())) {
                throw new ValidationException("Effective date falls inside an existing salary assignment period");
            }
        }
    }



    /**
     * Validate variable assignments - check variables exist and amounts are positive
     */
    private void validateVariableAssignments(List<SalaryAssignmentVariableRequest> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new ValidationException("Variable assignments cannot be empty");
        }
        
        for (SalaryAssignmentVariableRequest line : lines) {
            // Check variable exists
            variableRepository.findById(line.getVariableId())
                    .orElseThrow(() -> new ResourceNotFoundException("Variable", "id", line.getVariableId()));
            
            // Check amount is positive
            if (line.getCalculatedAmount() == null || line.getCalculatedAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new ValidationException("Variable amount must be greater than zero");
            }
        }
    }


    /**
     * Sync job detail with salary assignment data
     */
    private void syncJobDetail(EmpSalaryAssignment assignment) {
        EmpJobDetail job = jobDetailRepository.findByEmployee_EmpNo(assignment.getEmployee().getEmpNo())
                .orElse(null);
        if (job == null) {
            return;
        }
        
        // Calculate CTC from variables
        BigDecimal ctcAnnual = assignment.getVariables().stream()
                .map(SalaryAssignmentVariable::getCalculatedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        
        job.setCtc(ctcAnnual);
        job.setSalaryCategory(assignment.getSalaryCategory());
        assignment.getVariables().stream()
                .filter(v -> v.getVariableName() != null
                        && v.getVariableName().toLowerCase().contains("basic"))
                .findFirst()
                .ifPresent(v -> job.setBasicSalary(v.getCalculatedAmount()));
        jobDetailRepository.save(job);
    }

    private SalaryAssignmentResponse toResponse(EmpSalaryAssignment a) {
        List<SalaryAssignmentVariableResponse> lines = a.getVariables().stream()
                .map(v -> SalaryAssignmentVariableResponse.builder()
                        .id(v.getId())
                        .variableId(v.getVariable().getId())
                        .variableName(v.getVariableName())
                        .amount(v.getCalculatedAmount())
                        .build())
                .toList();
        
        String empName = a.getEmployee().getEmpName();
        String deptName = null;
        Integer deptId = null;
        String desigName = null;
        Integer desigId = null;
        if (a.getEmployee().getJobDetail() != null) {
            if (a.getEmployee().getJobDetail().getDepartment() != null) {
                deptName = a.getEmployee().getJobDetail().getDepartment().getLookupValue();
                deptId = a.getEmployee().getJobDetail().getDepartment().getLookupId();
            }
            if (a.getEmployee().getJobDetail().getDesignation() != null) {
                desigName = a.getEmployee().getJobDetail().getDesignation().getLookupValue();
                desigId = a.getEmployee().getJobDetail().getDesignation().getLookupId();
            }
        }

        return SalaryAssignmentResponse.builder()
                .id(a.getId())
                .empNo(a.getEmployee().getEmpNo())
                .empName(empName)
                .departmentName(deptName)
                .departmentId(deptId)
                .designationName(desigName)
                .designationId(desigId)
                .salaryCategoryId(a.getSalaryCategory().getId())
                .salaryCategoryName(a.getSalaryCategory().getCategoryName())
                .totalSalary(a.getBasicSalary())
                .incrementAmount(a.getIncrementAmount())
                .effectiveDate(a.getEffectiveDate())
                .effectiveTo(a.getEffectiveTo())
                .status(a.getStatus())
                .approvedByEmpNo(a.getApprovedBy() != null ? a.getApprovedBy().getEmpNo() : null)
                .approvedByName(a.getApprovedBy() != null ? a.getApprovedBy().getEmpName() : a.getApprovedBySupport())
                .approvedAt(a.getApprovedAt())
                .rejectionReason(a.getRejectionReason())
                .isPercentageMode(a.getIsPercentageMode())
                .variables(lines)
                .build();
    }

    public boolean hasOpenAssignment(String empNo) {
        return assignmentRepository.existsByEmployee_EmpNoAndEffectiveToIsNull(empNo);
    }
}
