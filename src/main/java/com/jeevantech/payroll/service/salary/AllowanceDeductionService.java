package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.request.salary.AssignEmployeesRequest;
import com.jeevantech.payroll.dto.response.salary.*;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.salary.EmpAllowanceDeduction;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.salary.EmpAllowanceDeductionRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;
import java.time.LocalDate;
import java.time.YearMonth;

/**
 * Service for managing allowance and deduction assignments (batch model)
 * 
 * Batch Assignment Model:
 * - Multiple employees are assigned together with the same assign_id
 * - Each batch has a variable_id pointing to master_variable table
 * - Amount can be overridden per employee
 * - Status can be managed at batch or individual employee level
 * 
 * Database Schema (emp_allowance_deduction):
 * - id: Primary key
 * - assign_id: Batch grouping (multiple employees share same ID)
 * - emp_no: FK to emp_master
 * - variable_id: FK to master_variable
 * - variable_type: ALLOWANCE or DEDUCTION
 * - amount: Amount to apply (override variable default)
 * - effective_from_date: When assignment becomes effective
 * - status: ACTIVE or INACTIVE
 * - Audit fields
 * - UNIQUE(assign_id, emp_no)
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AllowanceDeductionService {

    private final EmpAllowanceDeductionRepository assignmentRepository;
    private final EmpMasterRepository empMasterRepository;
    private final EntityManager entityManager;
    private final com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository salaryAssignmentRepository;
    /** Month-specific lines need that month's attendance finalized (guided payroll process). */
    private final com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard prerequisiteGuard;

    // ============= Batch Assignment Operations =============

    /**
     * List all assignment batches grouped by assign_id
     */
    @Transactional(readOnly = true)
    public Page<AssignmentListingResponse> listAssignments(Pageable pageable) {
        return listAssignments(pageable, null, null, null);
    }

    @Transactional(readOnly = true)
    public Page<AssignmentListingResponse> listAssignments(Pageable pageable,
                                                          String variableName,
                                                          Integer branchId,
                                                          String effectiveFromDate) {
        Specification<EmpAllowanceDeduction> spec = (root, query, cb) -> {
            var p = cb.conjunction();
            if (variableName != null && !variableName.isBlank()) {
                p = cb.and(p, cb.like(cb.lower(root.get("variableName")), "%" + variableName.trim().toLowerCase() + "%"));
            }
            if (branchId != null) {
                p = cb.and(p, cb.equal(root.join("employee").join("jobDetail").get("branch").get("branchId"), branchId));
            }
            if (effectiveFromDate != null && !effectiveFromDate.isBlank()) {
                YearMonth ym = YearMonth.parse(effectiveFromDate);
                LocalDate start = ym.atDay(1);
                LocalDate end = ym.atEndOfMonth();
                p = cb.and(p, cb.between(root.get("effectiveFromDate"), start, end));
            }
            return p;
        };

        Page<EmpAllowanceDeduction> assignments = assignmentRepository.findAll(spec, pageable);

        Map<Integer, AssignmentListingResponse> groupedMap = new LinkedHashMap<>();

        for (EmpAllowanceDeduction record : assignments) {
            Integer assignId = record.getAssignId();

            if (!groupedMap.containsKey(assignId)) {
                groupedMap.put(assignId, AssignmentListingResponse.builder()
                        .assignmentId(assignId)
                        .variableType(record.getVariableType())
                        .variableId(record.getVariableId())
                        .amount(record.getAmount())
                        .effectiveFromDate(record.getEffectiveFromDate())
                        .status(record.getStatus())
                        .build());
            }
        }

        List<AssignmentListingResponse> content = groupedMap.values().stream()
                .peek(assignment -> {
                    long count = assignmentRepository.countByAssignId(assignment.getAssignmentId());
                    assignment.setTotalEmployees(count);
                })
                .collect(Collectors.toList());

        return new PageImpl<>(content, pageable, assignments.getTotalElements());
    }

    /**
     * New: Return flat paginated list of individual employee assignments with extended filters
     */
    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<com.jeevantech.payroll.dto.response.salary.EmpAllowanceDeductionResponse>
    listAssignments(Pageable pageable,
                    String searchTerm,
                    Integer departmentId,
                    Integer designationId,
                    Integer divisionId,
                    Integer categoryId,
                    String gender,
                    String accommodation,
                    Integer branchId,
                    String variableType,
                    String variableName,
                    String effectiveFromDate) {
        return listAssignments(pageable, searchTerm, departmentId, designationId, divisionId, categoryId,
                gender, accommodation, branchId, variableType, variableName, effectiveFromDate, null);
    }

    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<com.jeevantech.payroll.dto.response.salary.EmpAllowanceDeductionResponse>
    listAssignments(Pageable pageable,
                    String searchTerm,
                    Integer departmentId,
                    Integer designationId,
                    Integer divisionId,
                    Integer categoryId,
                    String gender,
                    String accommodation,
                    Integer branchId,
                    String variableType,
                    String variableName,
                    String effectiveFromDate,
                    String payMonth) {

        Specification<EmpAllowanceDeduction> spec = (root, query, cb) -> {
            var predicates = new ArrayList<Predicate>();

            Join<Object, Object> empJoin = root.join("employee", JoinType.LEFT);
            Join<Object, Object> jobJoin = empJoin.join("jobDetail", JoinType.LEFT);

            if (searchTerm != null && !searchTerm.isBlank()) {
                String s = "%" + searchTerm.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(empJoin.get("empNo")), s),
                        cb.like(cb.lower(empJoin.get("empName")), s)
                ));
            }

            if (departmentId != null) {
                predicates.add(cb.equal(jobJoin.join("department", JoinType.LEFT).get("lookupId"), departmentId));
            }
            if (designationId != null) {
                predicates.add(cb.equal(jobJoin.join("designation", JoinType.LEFT).get("lookupId"), designationId));
            }
            if (divisionId != null) {
                predicates.add(cb.equal(jobJoin.join("division", JoinType.LEFT).get("lookupId"), divisionId));
            }
            if (categoryId != null) {
                predicates.add(cb.or(
                        cb.equal(jobJoin.join("salaryCategory", jakarta.persistence.criteria.JoinType.LEFT).get("id"), categoryId),
                        cb.equal(jobJoin.join("category", jakarta.persistence.criteria.JoinType.LEFT).get("lookupId"), categoryId)
                ));
            }

            if (gender != null && !gender.isBlank()) {
                predicates.add(cb.equal(cb.lower(empJoin.get("gender")), gender.trim().toLowerCase()));
            }
            if (accommodation != null && !accommodation.isBlank()) {
                var accomJoin = jobJoin.join("accommodation", JoinType.LEFT);
                try {
                    Integer accomId = Integer.parseInt(accommodation.trim());
                    predicates.add(cb.equal(accomJoin.get("lookupId"), accomId));
                } catch (NumberFormatException e) {
                    predicates.add(cb.equal(cb.lower(accomJoin.get("lookupValue")), accommodation.trim().toLowerCase()));
                }
            }

            if (branchId != null) {
                predicates.add(cb.equal(jobJoin.join("branch", JoinType.LEFT).get("branchId"), branchId));
            }

            if (variableType != null && !variableType.isBlank()) {
                predicates.add(cb.equal(cb.lower(root.get("variableType")), variableType.trim().toLowerCase()));
            }
            if (variableName != null && !variableName.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("variableName")), "%" + variableName.trim().toLowerCase() + "%"));
            }

            if (effectiveFromDate != null && !effectiveFromDate.isBlank()) {
                java.time.LocalDate date = java.time.LocalDate.parse(effectiveFromDate);
                predicates.add(cb.equal(root.get("effectiveFromDate"), date));
            }
            if (payMonth != null && !payMonth.isBlank()) {
                predicates.add(cb.equal(root.get("payMonth"), payMonth.trim()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        var page = assignmentRepository.findAll(spec, pageable);

        // One query per pay month on this page, not one per row.
        Map<String, List<String>> empNosByMonth = new HashMap<>();
        for (EmpAllowanceDeduction r : page.getContent()) {
            if (r.getPayMonth() != null && r.getEmployee() != null) {
                empNosByMonth.computeIfAbsent(r.getPayMonth(), k -> new ArrayList<>()).add(r.getEmployee().getEmpNo());
            }
        }
        Map<String, Set<String>> lockedByMonth = new HashMap<>();
        empNosByMonth.forEach((m, emps) -> lockedByMonth.put(m, prerequisiteGuard.inPayrollRun(m, emps)));

        var content = page.getContent().stream().map(record -> {
            var emp = record.getEmployee();
            String department = "";
            String designation = "";
            if (emp != null && emp.getJobDetail() != null) {
                if (emp.getJobDetail().getDepartment() != null) {
                    department = emp.getJobDetail().getDepartment().getLookupValue();
                }
                if (emp.getJobDetail().getDesignation() != null) {
                    designation = emp.getJobDetail().getDesignation().getLookupValue();
                }
            }

            return com.jeevantech.payroll.dto.response.salary.EmpAllowanceDeductionResponse.builder()
                    .id(record.getId())
                    .assignmentId(record.getAssignId())
                    .empNo(emp != null ? emp.getEmpNo() : null)
                    .empName(emp != null ? emp.getEmpName() : null)
                    .department(department)
                    .designation(designation)
                    .variableType(record.getVariableType())
                    .variableId(record.getVariableId())
                    .variableName(record.getVariableName())
                    .amount(record.getAmount())
                    .effectiveFromDate(record.getEffectiveFromDate())
                    .payMonth(record.getPayMonth())
                    .status(record.getStatus())
                    .locked(emp != null && record.getPayMonth() != null
                            && lockedByMonth.getOrDefault(record.getPayMonth(), Set.of()).contains(emp.getEmpNo()))
                    .createdBy(record.getCreatedBy())
                    .createdDateTime(record.getCreatedDateTime())
                    .updatedBy(record.getUpdatedBy())
                    .updatedDateTime(record.getUpdatedDateTime())
                    .build();
        }).collect(java.util.stream.Collectors.toList());

        return new PageImpl<>(content, pageable, page.getTotalElements());
    }

    /**
     * Get details of an assignment batch including all assigned employees
     */
    @Transactional(readOnly = true)
    public AssignmentDetailsResponse getAssignmentDetails(Integer assignId) {
        Page<EmpAllowanceDeduction> assignments = assignmentRepository.findByAssignId(
                assignId, 
                org.springframework.data.domain.PageRequest.of(0, 1)
        );
        
        if (assignments.isEmpty()) {
            throw new ResourceNotFoundException("Assignment", "assignId", assignId);
        }
        
        EmpAllowanceDeduction firstRecord = assignments.getContent().get(0);
        long totalEmployees = assignmentRepository.countByAssignId(assignId);
        
        Page<EmpAllowanceDeduction> allRecords = assignmentRepository.findByAssignId(
                assignId,
                org.springframework.data.domain.PageRequest.of(0, (int) totalEmployees)
        );
        
        List<AssignmentDetailsResponse.EmployeeDetail> employees = allRecords.getContent()
                .stream()
                .map(record -> {
                    EmpMaster emp = record.getEmployee();
                    String department = "";
                    String designation = "";
                    
                    if (emp.getJobDetail() != null) {
                        if (emp.getJobDetail().getDepartment() != null) {
                            department = emp.getJobDetail().getDepartment().getLookupValue();
                        }
                        if (emp.getJobDetail().getDesignation() != null) {
                            designation = emp.getJobDetail().getDesignation().getLookupValue();
                        }
                    }
                    
                    return AssignmentDetailsResponse.EmployeeDetail.builder()
                            .empNo(emp.getEmpNo())
                            .empName(emp.getEmpName())
                            .department(department)
                            .designation(designation)
                            .status(record.getStatus())
                            .build();
                })
                .collect(Collectors.toList());
        
        return AssignmentDetailsResponse.builder()
                .assignmentId(assignId)
                .variableType(firstRecord.getVariableType())
                .variableName(firstRecord.getVariableName())
                .variableId(firstRecord.getVariableId())
                .amount(firstRecord.getAmount())
                .effectiveFromDate(firstRecord.getEffectiveFromDate())
                .status(firstRecord.getStatus())
                .totalEmployees(totalEmployees)
                .employees(employees)
                .build();
    }

    /**
     * Assign multiple employees to a variable in ONE batch
     * Generates ONE assign_id for all selected employees
     * 
     * Example request (Single Employee):
     * {
     *   "variableType": "ALLOWANCE",
     *   "variableName": "House Rent Allowance",
     *   "variableId": 5,
     *   "amount": 5000.00,
     *   "effectiveFromDate": "2026-05-08",
     *   "employees": [
     *     { "empNo": "EMP001" }
     *   ]
     * }
     * 
     * Example request (Bulk Assignment):
     * {
     *   "variableType": "DEDUCTION",
     *   "variableName": "Manager",
     *   "variableId": 6,
     *   "amount": 2500.00,
     *   "effectiveFromDate": "2026-05-01",
     *   "employees": [
     *     { "empNo": "EMP001" },
     *     { "empNo": "EMP042" },
     *     { "empNo": "EMP087" }
     *   ]
     * }
     * 
     * @return Map with assignId, success/fail counts, and details
     */
    public Map<String, Object> assignEmployees(AssignEmployeesRequest request) {
        log.info("Starting assignEmployees: variableType={}, variableId={}, employees={}", 
                request.getVariableType(), request.getVariableId(), request.getEmployees().size());
        
        // Validation
        if (request.getVariableType() == null || request.getVariableType().isBlank()) {
            throw new ValidationException("Variable type is required");
        }
        if (request.getVariableId() == null) {
            throw new ValidationException("Variable ID is required");
        }
        if (request.getEmployees() == null || request.getEmployees().isEmpty()) {
            throw new ValidationException("At least one employee must be selected");
        }
        assertSalaryFinalized(request);
        if (request.getPayMonth() != null && !request.getPayMonth().isBlank()) {
            prerequisiteGuard.assertNotInPayrollRun(request.getPayMonth().trim(),
                    request.getEmployees().stream().map(e -> e.getEmpNo()).filter(java.util.Objects::nonNull).toList(),
                    "allowances and deductions");
        }
        if (request.getPayMonth() != null && !request.getPayMonth().isBlank()) {
            prerequisiteGuard.assertAttendanceFinalized(request.getPayMonth().trim(),
                    request.getEmployees().stream().map(e -> e.getEmpNo()).filter(java.util.Objects::nonNull).toList(),
                    "allowances and deductions");
        }
        boolean hasTopAmount = request.getAmount() != null && request.getAmount().compareTo(BigDecimal.ZERO) > 0;
        boolean anyEmpHasAmount = request.getEmployees().stream()
                .anyMatch(e -> e.getAmount() != null && e.getAmount().compareTo(BigDecimal.ZERO) >= 0);
        if (!hasTopAmount && !anyEmpHasAmount) {
            throw new ValidationException("Amount must be greater than 0");
        }

        try {
            Map<String, Object> result = doAssignEmployees(request);
            // Nothing was saved: say so as an error, not a "success" with the reasons buried in the details.
            if (Integer.valueOf(0).equals(result.get("successCount"))) {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> details = (List<Map<String, Object>>) result.get("details");
                String reasons = details.stream().map(d -> d.get("empNo") + ": " + d.get("error"))
                        .limit(5).collect(java.util.stream.Collectors.joining("; "));
                throw new ValidationException("Nothing was assigned. " + reasons);
            }
            return result;
        } catch (ValidationException e) {
            throw e;
        } catch (Exception e) {
            log.error("Error during assignment", e);
            throw e;
        }
    }

    /**
     * Allowances and deductions can only be given to employees whose salary is finalized (an
     * approved, ACTIVE salary assignment covering the pay month).
     */
    private void assertSalaryFinalized(AssignEmployeesRequest request) {
        java.time.YearMonth ym;
        try {
            ym = request.getPayMonth() != null && !request.getPayMonth().isBlank()
                    ? java.time.YearMonth.parse(request.getPayMonth().trim())
                    : java.time.YearMonth.now();
        } catch (java.time.format.DateTimeParseException ex) {
            throw new ValidationException("Pay month must be in yyyy-MM format");
        }
        List<String> empNos = request.getEmployees().stream()
                .map(e -> e.getEmpNo()).filter(java.util.Objects::nonNull).distinct().toList();
        Set<String> finalized = new java.util.HashSet<>(salaryAssignmentRepository
                .findEmpNosWithFinalizedSalaryInPeriod(empNos, ym.atDay(1), ym.atEndOfMonth()));
        List<String> missing = empNos.stream().filter(e -> !finalized.contains(e)).toList();
        if (!missing.isEmpty()) {
            String sample = String.join(", ", missing.stream().limit(8).toList()) + (missing.size() > 8 ? ", ..." : "");
            throw new ValidationException("Allowances and deductions can only be given to employees whose salary is finalized. "
                    + "Salary is not finalized for " + missing.size() + " employee(s): " + sample + ".");
        }
    }

    /**
     * Actual assignment logic (transactional)
     */
    @Transactional
    private Map<String, Object> doAssignEmployees(AssignEmployeesRequest request) {
        Integer assignId = generateNextAssignId();
        log.info("Generated assignId: {}", assignId);
        
        List<Map<String, Object>> results = new ArrayList<>();
        int successCount = 0;

        for (AssignEmployeesRequest.EmployeeAssignmentRequest empReq : request.getEmployees()) {
            try {
                assignSingleEmployee(empReq.getEmpNo(), assignId, request, empReq.getAmount());
                successCount++;
                results.add(Map.of("empNo", empReq.getEmpNo(), "status", "SUCCESS"));
            } catch (Exception e) {
                log.error("Failed to assign employee {}: {}", empReq.getEmpNo(), e.getMessage());
                results.add(Map.of("empNo", empReq.getEmpNo(), "status", "FAILED", "error", e.getMessage()));
            }
        }

        Map<String, Object> response = Map.of(
                "assignId", assignId,
                "totalEmployees", request.getEmployees().size(),
                "successCount", successCount,
                "failedCount", request.getEmployees().size() - successCount,
                "details", results
        );
        
        log.info("Assignment complete: assignId={}, success={}", assignId, successCount);
        return response;
    }

    /**
     * Assign single employee to a batch
     */
    private void assignSingleEmployee(String empNo, Integer assignId, AssignEmployeesRequest request, BigDecimal empAmount) {
        EmpMaster emp = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", empNo));
        
        Optional<EmpAllowanceDeduction> existing = assignmentRepository.findByAssignIdAndEmployee_EmpNo(assignId, empNo);
        if (existing.isPresent()) {
            throw new ValidationException("Employee " + empNo + " is already assigned to this batch");
        }

        // One ACTIVE assignment per employee per variable per pay month. variableId fixes both the
        // variable type and the name, so it is the uniqueness key together with the pay month.
        if (request.getPayMonth() != null && assignmentRepository.existsByEmployee_EmpNoAndVariableIdAndPayMonthAndStatus(
                empNo, request.getVariableId(), request.getPayMonth(), "ACTIVE")) {
            throw new ValidationException("Employee " + empNo + " already has " + request.getVariableName()
                    + " assigned for " + request.getPayMonth());
        }

        BigDecimal effectiveAmount = empAmount != null ? empAmount : request.getAmount();
        EmpAllowanceDeduction assignment = EmpAllowanceDeduction.builder()
                .assignId(assignId)
                .employee(emp)
                .variableType(request.getVariableType())
                .variableId(request.getVariableId())
                .variableName(request.getVariableName())
                .amount(effectiveAmount)
                .effectiveFromDate(request.getEffectiveFromDate())
                .payMonth(request.getPayMonth())
                .status("ACTIVE")
                .build();

        assignmentRepository.save(assignment);
        log.debug("Assigned employee {} to batch {} with variable: {} and amount: {}", empNo, assignId, request.getVariableName(), effectiveAmount);
    }

    /**
     * Update all assignments in a batch (amount or status for all employees)
     */
    @Transactional
    public Map<String, Object> updateAssignment(Integer assignId, BigDecimal amount, String status) {
        Page<EmpAllowanceDeduction> assignments = assignmentRepository.findByAssignId(
                assignId,
                org.springframework.data.domain.PageRequest.of(0, Integer.MAX_VALUE)
        );

        if (assignments.isEmpty()) {
            throw new ResourceNotFoundException("Assignment", "assignId", assignId);
        }

        assertLinesNotInRun(assignments.getContent());
        int updateCount = 0;
        for (EmpAllowanceDeduction record : assignments.getContent()) {
            if (amount != null) {
                record.setAmount(amount);
            }
            if (status != null) {
                record.setStatus(status);
            }
            assignmentRepository.save(record);
            updateCount++;
        }

        return Map.of(
                "assignId", assignId,
                "updatedRecords", updateCount,
                "message", "Assignment batch updated successfully"
        );
    }


    /** Lines tied to a month cannot be changed once the employee is in that month's payroll run. */
    private void assertLinesNotInRun(Collection<EmpAllowanceDeduction> records) {
        Map<String, List<String>> byMonth = new HashMap<>();
        for (EmpAllowanceDeduction r : records) {
            if (r.getPayMonth() != null && r.getEmployee() != null) {
                byMonth.computeIfAbsent(r.getPayMonth(), k -> new ArrayList<>()).add(r.getEmployee().getEmpNo());
            }
        }
        byMonth.forEach((m, emps) -> prerequisiteGuard.assertNotInPayrollRun(m, emps, "allowances and deductions"));
    }

    /**
     * Remove an entire assignment batch (delete all employees in batch)
     */
    @Transactional
    public void removeAssignment(Integer assignId) {
        Page<EmpAllowanceDeduction> assignments = assignmentRepository.findByAssignId(
                assignId,
                org.springframework.data.domain.PageRequest.of(0, Integer.MAX_VALUE)
        );

        if (assignments.isEmpty()) {
            throw new ResourceNotFoundException("Assignment", "assignId", assignId);
        }

        assertLinesNotInRun(assignments.getContent());
        assignmentRepository.deleteAll(assignments.getContent());
        log.info("Removed assignment batch {}", assignId);
    }

    /**
     * Remove single employee from assignment batch
     */
    @Transactional
    public void removeEmployeeFromAssignment(Integer assignId, String empNo) {
        Optional<EmpAllowanceDeduction> assignment = assignmentRepository.findByAssignIdAndEmployee_EmpNo(assignId, empNo);
        
        if (assignment.isEmpty()) {
            throw new ResourceNotFoundException("Assignment", "assignId", assignId);
        }

        assertLinesNotInRun(List.of(assignment.get()));
        assignmentRepository.delete(assignment.get());
        log.info("Removed employee {} from batch {}", empNo, assignId);
    }

    /**
     * Generate next assign_id for batch grouping
     */
    private Integer generateNextAssignId() {
        try {
            Object result = entityManager.createNativeQuery(
                    "SELECT nextval('emp_allowance_deduction_assign_id_seq')"
            ).getSingleResult();
            if (result != null) {
                Integer nextId = ((Number) result).intValue();
                log.info("Generated assignment ID from sequence: {}", nextId);
                return nextId;
            } else {
                log.warn("Sequence returned null, using default 1");
                return 1;
            }
        } catch (Exception e) {
            log.error("Error generating assignment ID from sequence, falling back to manual increment: {}", e.getMessage(), e);
            // Fallback: query the max and increment
            try {
                Object maxResult = entityManager.createQuery(
                        "SELECT COALESCE(MAX(e.assignId), 0) FROM EmpAllowanceDeduction e"
                ).getSingleResult();

                Integer maxId = ((Number) maxResult).intValue();
                Integer nextAssignmentId = maxId + 1;
                log.info("Using fallback ID generation: maxId={}, nextId={}", maxId, nextAssignmentId);
                return nextAssignmentId;
            } catch (Exception fallbackError) {
                log.error("Fallback ID generation also failed: {}", fallbackError.getMessage(), fallbackError);
                throw new RuntimeException("Failed to generate assignment ID", fallbackError);
            }
        }
    }
}
