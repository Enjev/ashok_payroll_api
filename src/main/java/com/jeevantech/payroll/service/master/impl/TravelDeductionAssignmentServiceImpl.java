package com.jeevantech.payroll.service.master.impl;

import com.jeevantech.payroll.dto.request.employee.TravelDeductionAssignmentRequest;
import com.jeevantech.payroll.dto.response.employee.TravelDeductionAssignmentResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.employee.EmpTravelDeductionAssignment;
import com.jeevantech.payroll.entity.master.MasterTravelDeduction;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpTravelDeductionAssignmentRepository;
import com.jeevantech.payroll.repository.master.MasterTravelDeductionRepository;
import com.jeevantech.payroll.service.master.TravelDeductionAssignmentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Service
@RequiredArgsConstructor
public class TravelDeductionAssignmentServiceImpl implements TravelDeductionAssignmentService {

    private final com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard prerequisiteGuard;
    private final MasterTravelDeductionRepository travelDeductionRepository;
    private final EmpTravelDeductionAssignmentRepository assignmentRepository;
    private final EmpMasterRepository empMasterRepository;

    @Override
    @Transactional
    public List<TravelDeductionAssignmentResponse> assignEmployees(
            Integer travelDeductionId,
            TravelDeductionAssignmentRequest request) {

        MasterTravelDeduction tdRule = travelDeductionRepository.findById(travelDeductionId)
                .orElseThrow(() -> new ResourceNotFoundException("Travel deduction rule not found: " + travelDeductionId));

        if (request.getEmpNos() == null || request.getEmpNos().isEmpty()) {
            return Collections.emptyList();
        }

        List<String> trimmedEmpNos = request.getEmpNos().stream()
                .filter(StringUtils::hasText)
                .map(String::trim)
                .distinct()
                .toList();

        if (trimmedEmpNos.isEmpty()) {
            return Collections.emptyList();
        }

        // H-20: 1. Bulk fetch employees to eliminate N individual database queries
        Map<String, EmpMaster> employeeMap = empMasterRepository.findAllById(trimmedEmpNos).stream()
                .collect(Collectors.toMap(EmpMaster::getEmpNo, Function.identity()));

        List<String> missing = trimmedEmpNos.stream().filter(n -> !employeeMap.containsKey(n)).toList();
        if (!missing.isEmpty()) {
            throw new ResourceNotFoundException("Employees not found: " + String.join(", ", missing));
        }

        LocalDate effectiveFrom = request.getEffectiveFrom() != null ? request.getEffectiveFrom() : LocalDate.now();
        LocalDate effectiveTo = request.getEffectiveTo();
        String status = StringUtils.hasText(request.getStatus()) ? request.getStatus() : "ACTIVE";
        if (effectiveTo != null && effectiveTo.isBefore(effectiveFrom)) {
            throw new ValidationException("Travel till date cannot be before the travel from date");
        }
        if ("ACTIVE".equals(status)) {
            rejectOverlap(assignmentRepository.findLivePeriods(trimmedEmpNos), null, effectiveFrom, effectiveTo);
        }

        trimmedEmpNos.forEach(n -> prerequisiteGuard.assertNoRunBetween(n, effectiveFrom, effectiveTo, "travel deductions"));

        // Always a new row: earlier periods stay as the employee's travel history.
        List<EmpTravelDeductionAssignment> toSave = new ArrayList<>();
        for (String empNo : trimmedEmpNos) {
            toSave.add(EmpTravelDeductionAssignment.builder()
                    .travelDeduction(tdRule)
                    .employee(employeeMap.get(empNo))
                    .effectiveFrom(effectiveFrom)
                    .effectiveTo(effectiveTo)
                    .status(status)
                    .build());
        }

        // H-20: 3. Batch persist in a single bulk operation
        List<EmpTravelDeductionAssignment> savedAssignments = assignmentRepository.saveAll(toSave);
        log.info("Assigned {} employees to travel deduction rule {}", savedAssignments.size(), travelDeductionId);
        return savedAssignments.stream().map(this::mapToResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<TravelDeductionAssignmentResponse> getAssignments(
            Integer travelDeductionId,
            String searchTerm,
            Integer departmentId,
            Integer branchId,
            String status,
            Pageable pageable) {

        String searchPattern = StringUtils.hasText(searchTerm)
                ? "%" + searchTerm.trim().toLowerCase() + "%"
                : null;

        Page<EmpTravelDeductionAssignment> page = assignmentRepository.searchAssignments(
                travelDeductionId,
                searchPattern,
                departmentId,
                branchId,
                StringUtils.hasText(status) ? status.trim() : null,
                pageable);

        return page.map(this::mapToResponse);
    }

    @Override
    @Transactional
    public TravelDeductionAssignmentResponse endAssignment(Integer travelDeductionId, Long assignmentId,
                                                           LocalDate lastTravelDate) {
        EmpTravelDeductionAssignment assignment = findInRule(travelDeductionId, assignmentId);
        LocalDate from = assignment.getEffectiveFrom();
        if (from != null && lastTravelDate.isBefore(from)) {
            throw new ValidationException("Travel till date cannot be before the travel from date (" + from
                    + "). If this entry was added by mistake, delete it instead.");
        }
        if ("ACTIVE".equals(assignment.getStatus())) {
            rejectOverlap(assignmentRepository.findLivePeriods(List.of(assignment.getEmployee().getEmpNo())),
                    assignmentId, from, lastTravelDate);
        }
        prerequisiteGuard.assertPeriodChangeNotInRun(assignment.getEmployee().getEmpNo(), from,
                assignment.getEffectiveTo(), from, lastTravelDate, "travel deductions");
        assignment.setEffectiveTo(lastTravelDate);
        log.info("Travel assignment {} of rule {} ends on {}", assignmentId, travelDeductionId, lastTravelDate);
        return mapToResponse(assignmentRepository.save(assignment));
    }

    @Override
    @Transactional
    public void removeAssignment(Integer travelDeductionId, Long assignmentId) {
        EmpTravelDeductionAssignment assignment = findInRule(travelDeductionId, assignmentId);
        prerequisiteGuard.assertNoRunBetween(assignment.getEmployee().getEmpNo(), assignment.getEffectiveFrom(),
                assignment.getEffectiveTo(), "travel deductions");
        assignmentRepository.delete(assignment);
        log.info("Deleted travel deduction assignment: {} for rule {}", assignmentId, travelDeductionId);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<TravelDeductionAssignmentResponse> getReport(
            String searchTerm, Integer departmentId, Integer branchId, String status,
            LocalDate from, LocalDate to, Pageable pageable) {
        String searchPattern = StringUtils.hasText(searchTerm) ? "%" + searchTerm.trim().toLowerCase() + "%" : null;
        return assignmentRepository.searchReport(
                searchPattern, departmentId, branchId,
                StringUtils.hasText(status) ? status.trim() : null,
                from != null ? from : LocalDate.of(1900, 1, 1),
                to != null ? to : LocalDate.of(9999, 12, 31),
                pageable).map(this::mapToResponse);
    }

    private EmpTravelDeductionAssignment findInRule(Integer travelDeductionId, Long assignmentId) {
        EmpTravelDeductionAssignment assignment = assignmentRepository.findById(assignmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Assignment not found: " + assignmentId));
        if (!assignment.getTravelDeduction().getId().equals(travelDeductionId)) {
            throw new ValidationException("Assignment does not belong to travel deduction rule: " + travelDeductionId);
        }
        return assignment;
    }

    /** An employee can be on only one bus rule on any given day (null date = open ended). */
    private void rejectOverlap(List<EmpTravelDeductionAssignment> existing, Long ignoreId,
                               LocalDate from, LocalDate to) {
        List<String> clashes = existing.stream()
                .filter(a -> ignoreId == null || !ignoreId.equals(a.getId()))
                .filter(a -> to == null || a.getEffectiveFrom() == null || !a.getEffectiveFrom().isAfter(to))
                .filter(a -> from == null || a.getEffectiveTo() == null || !a.getEffectiveTo().isBefore(from))
                .map(a -> a.getEmployee().getEmpNo() + " (" + describe(a) + ")")
                .toList();
        if (!clashes.isEmpty()) {
            throw new ValidationException("Travel dates overlap an existing travel period for: "
                    + String.join(", ", clashes));
        }
    }

    private static String describe(EmpTravelDeductionAssignment a) {
        DateTimeFormatter f = DateTimeFormatter.ofPattern("dd/MM/yyyy");
        String from = a.getEffectiveFrom() == null ? "start" : a.getEffectiveFrom().format(f);
        return a.getEffectiveTo() == null ? "from " + from : from + " to " + a.getEffectiveTo().format(f);
    }

    private static String ruleName(MasterTravelDeduction rule) {
        String category = rule.getSalaryCategory() != null ? rule.getSalaryCategory().getCategoryName() : null;
        String variable = rule.getVariable() != null ? rule.getVariable().getVariableName() : null;
        return Stream.of(category, variable).filter(StringUtils::hasText).collect(Collectors.joining(" - "));
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> getAssignedEmpNos(Integer travelDeductionId) {
        return assignmentRepository.findAssignedEmpNos(travelDeductionId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> getAllAssignedEmpNos() {
        return assignmentRepository.findAllAssignedEmpNos();
    }

    private TravelDeductionAssignmentResponse mapToResponse(EmpTravelDeductionAssignment entity) {
        EmpMaster emp = entity.getEmployee();
        EmpJobDetail job = emp != null ? emp.getJobDetail() : null;

        String deptName = null;
        Integer deptId = null;
        String desigName = null;
        String branchName = null;
        Integer branchId = null;
        String accomName = null;

        if (job != null) {
            if (job.getDepartment() != null) {
                deptName = job.getDepartment().getLookupValue();
                deptId = job.getDepartment().getLookupId();
            }
            if (job.getDesignation() != null) {
                desigName = job.getDesignation().getLookupValue();
            }
            if (job.getBranch() != null) {
                branchName = job.getBranch().getBranchName();
                branchId = job.getBranch().getBranchId();
            }
            if (job.getAccommodation() != null) {
                accomName = job.getAccommodation().getLookupValue();
            }
        }

        return TravelDeductionAssignmentResponse.builder()
                .id(entity.getId())
                .travelDeductionId(entity.getTravelDeduction().getId())
                .empNo(emp != null ? emp.getEmpNo() : null)
                .empName(emp != null ? emp.getEmpName() : null)
                .department(deptName)
                .departmentId(deptId)
                .designation(desigName)
                .branchName(branchName)
                .branchId(branchId)
                .accommodation(accomName)
                .effectiveFrom(entity.getEffectiveFrom())
                .effectiveTo(entity.getEffectiveTo())
                .status(entity.getStatus())
                .ruleName(ruleName(entity.getTravelDeduction()))
                .amountPerDay(entity.getTravelDeduction().getDeductionAmountPerDay())
                .build();
    }
}
