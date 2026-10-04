package com.jeevantech.payroll.service.report.impl;

import com.jeevantech.payroll.dto.request.employee.EmployeeSearchCriteria;
import com.jeevantech.payroll.dto.response.report.AllowanceDeductionReportItem;
import com.jeevantech.payroll.dto.response.report.AllowanceDeductionReportResponse;
import com.jeevantech.payroll.dto.response.salary.AllowanceDeductionPreviewResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.entity.salary.EmpAllowanceDeduction;
import com.jeevantech.payroll.repository.master.MasterVariableRepository;
import com.jeevantech.payroll.repository.salary.EmpAllowanceDeductionRepository;
import com.jeevantech.payroll.service.report.AllowanceDeductionReportService;
import com.jeevantech.payroll.service.salary.AllowanceDeductionPreviewService;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class AllowanceDeductionReportServiceImpl implements AllowanceDeductionReportService {

    private final MasterVariableRepository masterVariableRepository;
    private final EmpAllowanceDeductionRepository assignmentRepository;
    private final AllowanceDeductionPreviewService previewService;

    @Override
    @Transactional(readOnly = true)
    public AllowanceDeductionReportResponse getAllowanceDeductionReport(
            String payMonth,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer designationId,
            String gender,
            String accommodation,
            Integer categoryId,
            String variableType,
            Integer variableId,
            String variableName,
            String searchTerm) {

        if (payMonth == null || payMonth.trim().isEmpty()) {
            payMonth = YearMonth.now().format(DateTimeFormatter.ofPattern("yyyy-MM"));
        } else {
            payMonth = payMonth.trim();
        }

        // 1. Fetch active master variables of type 1 (Incentive) and 2 (Deduction)
        List<MasterVariable> masterIncentives = masterVariableRepository.findByTypeAndStatus(1, 1);
        List<MasterVariable> masterDeductions = masterVariableRepository.findByTypeAndStatus(2, 1);

        Map<Integer, MasterVariable> masterVarMap = new HashMap<>();
        Map<String, MasterVariable> masterVarByName = new HashMap<>();

        for (MasterVariable mv : masterIncentives) {
            masterVarMap.put(mv.getId(), mv);
            if (mv.getVariableName() != null) {
                masterVarByName.put(mv.getVariableName().trim().toLowerCase(), mv);
            }
        }
        for (MasterVariable mv : masterDeductions) {
            masterVarMap.put(mv.getId(), mv);
            if (mv.getVariableName() != null) {
                masterVarByName.put(mv.getVariableName().trim().toLowerCase(), mv);
            }
        }

        // Selected variable
        MasterVariable selectedMv = null;
        if (variableId != null) {
            selectedMv = masterVarMap.get(variableId);
            if (selectedMv == null) {
                selectedMv = masterVariableRepository.findById(variableId).orElse(null);
            }
        }
        if (selectedMv == null && variableName != null && !variableName.trim().isEmpty()) {
            selectedMv = masterVarByName.get(variableName.trim().toLowerCase());
        }

        Integer accomId = null;
        if (accommodation != null && !accommodation.trim().isEmpty()) {
            try {
                accomId = Integer.parseInt(accommodation.trim());
            } catch (Exception ignored) {}
        }

        final Integer finalAccomId = accomId;
        final String finalPayMonth = payMonth;

        EmployeeSearchCriteria criteria = EmployeeSearchCriteria.builder()
                .branchId(branchId)
                .divisionId(divisionId)
                .departmentId(departmentId)
                .designationId(designationId)
                .gender(gender)
                .accommodationId(accomId)
                .categoryId(categoryId)
                .searchTerm(searchTerm)
                .status("ACTIVE")
                .build();

        // Map to track (empNo + "_" + normalizedVariableName) so we avoid duplicates if both assigned and master preview exist
        Map<String, AllowanceDeductionReportItem> itemsMap = new LinkedHashMap<>();
        Set<String> assignedEmpVarKeys = new HashSet<>();

        // 2. Fetch from emp_allowance_deduction for this payMonth
        Specification<EmpAllowanceDeduction> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("payMonth"), finalPayMonth));
            predicates.add(cb.equal(root.get("status"), "ACTIVE"));

            Join<Object, Object> empJoin = root.join("employee", JoinType.LEFT);
            Join<Object, Object> jobJoin = empJoin.join("jobDetail", JoinType.LEFT);

            if (searchTerm != null && !searchTerm.isBlank()) {
                String s = "%" + searchTerm.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(empJoin.get("empNo")), s),
                        cb.like(cb.lower(empJoin.get("empName")), s)
                ));
            }
            if (branchId != null) {
                predicates.add(cb.equal(jobJoin.join("branch", JoinType.LEFT).get("branchId"), branchId));
            }
            if (divisionId != null) {
                predicates.add(cb.equal(jobJoin.join("division", JoinType.LEFT).get("lookupId"), divisionId));
            }
            if (departmentId != null) {
                predicates.add(cb.equal(jobJoin.join("department", JoinType.LEFT).get("lookupId"), departmentId));
            }
            if (designationId != null) {
                predicates.add(cb.equal(jobJoin.join("designation", JoinType.LEFT).get("lookupId"), designationId));
            }
            if (gender != null && !gender.isBlank()) {
                predicates.add(cb.equal(cb.lower(empJoin.get("gender")), gender.trim().toLowerCase()));
            }
            if (categoryId != null) {
                predicates.add(cb.or(
                        cb.equal(jobJoin.join("salaryCategory", JoinType.LEFT).get("id"), categoryId),
                        cb.equal(jobJoin.join("category", JoinType.LEFT).get("lookupId"), categoryId)
                ));
            }
            if (finalAccomId != null) {
                predicates.add(cb.equal(jobJoin.join("accommodation", JoinType.LEFT).get("lookupId"), finalAccomId));
            }
            if (variableId != null) {
                predicates.add(cb.equal(root.get("variableId"), variableId));
            }
            if (variableName != null && !variableName.isBlank()) {
                predicates.add(cb.like(cb.lower(root.get("variableName")), "%" + variableName.trim().toLowerCase() + "%"));
            }
            if (variableType != null && !variableType.isBlank() && !"ALL".equalsIgnoreCase(variableType)) {
                String vt = variableType.trim().toUpperCase();
                if ("INCENTIVE".equals(vt)) {
                    predicates.add(cb.or(cb.equal(cb.upper(root.get("variableType")), "INCENTIVE"), cb.equal(cb.upper(root.get("variableType")), "ALLOWANCE")));
                } else if ("DEDUCTION".equals(vt)) {
                    predicates.add(cb.equal(cb.upper(root.get("variableType")), "DEDUCTION"));
                }
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        List<EmpAllowanceDeduction> assignedList = assignmentRepository.findAll(spec);
        for (EmpAllowanceDeduction record : assignedList) {
            EmpMaster emp = record.getEmployee();
            if (emp == null) continue;
            EmpJobDetail jd = emp.getJobDetail();

            String dept = jd != null && jd.getDepartment() != null ? jd.getDepartment().getLookupValue() : "-";
            String div = jd != null && jd.getDivision() != null ? jd.getDivision().getLookupValue() : "-";
            String desig = jd != null && jd.getDesignation() != null ? jd.getDesignation().getLookupValue() : "-";
            String cat = jd != null && jd.getSalaryCategory() != null ? jd.getSalaryCategory().getCategoryName()
                       : (jd != null && jd.getCategory() != null ? jd.getCategory().getLookupValue() : "-");
            String bName = jd != null && jd.getBranch() != null ? jd.getBranch().getBranchName() : "-";
            Integer bId = jd != null && jd.getBranch() != null ? jd.getBranch().getBranchId() : null;

            // Resolve canonical variable name from Master if possible
            String varName = record.getVariableName();
            MasterVariable mv = masterVarMap.get(record.getVariableId());
            if (mv != null && mv.getVariableName() != null && !mv.getVariableName().trim().isEmpty()) {
                varName = mv.getVariableName().trim();
            }

            String vType = "Deduction";
            if (mv != null) {
                vType = mv.getType() == 1 ? "Incentive" : "Deduction";
            } else if (record.getVariableType() != null) {
                String rawVt = record.getVariableType().toUpperCase();
                vType = (rawVt.contains("INCENTIVE") || rawVt.contains("ALLOWANCE")) ? "Incentive" : "Deduction";
            }

            AllowanceDeductionReportItem item = AllowanceDeductionReportItem.builder()
                    .empNo(emp.getEmpNo())
                    .empName(emp.getEmpName())
                    .category(cat)
                    .department(dept)
                    .division(div)
                    .designation(desig)
                    .branchName(bName)
                    .branchId(bId)
                    .gender(emp.getGender())
                    .accommodation(jd != null && jd.getAccommodation() != null ? jd.getAccommodation().getLookupValue() : "-")
                    .variableId(record.getVariableId())
                    .variableName(varName)
                    .amount(record.getAmount())
                    .variableType(vType)
                    .payMonth(finalPayMonth)
                    .calculationDetail(null)
                    .source("ASSIGNED")
                    .build();

            // Key by the assignment's own id so two assignments of the same variable to one employee both show.
            itemsMap.put("A_" + record.getId(), item);
            assignedEmpVarKeys.add(emp.getEmpNo() + "_" + (varName != null ? varName.toLowerCase() : ""));
        }

        // 3. For Master configuration preview variables (Mess Fee, Bus Fee, Attendance Reward):
        List<MasterVariable> previewVarsToRun = new ArrayList<>();
        if (selectedMv != null) {
            String n = selectedMv.getVariableName() == null ? "" : selectedMv.getVariableName().toLowerCase();
            if (isMasterCalcVariable(n)) {
                previewVarsToRun.add(selectedMv);
            }
        } else {
            // Find all master variables that match rule calculations
            for (MasterVariable mv : masterVarMap.values()) {
                String n = mv.getVariableName() == null ? "" : mv.getVariableName().toLowerCase();
                if (isMasterCalcVariable(n)) {
                    previewVarsToRun.add(mv);
                }
            }
        }

        boolean truncated = false;
        for (MasterVariable mv : previewVarsToRun) {
            try {
                Map<String, Object> previewResult = previewService.preview(
                        criteria, PageRequest.of(0, Integer.MAX_VALUE), mv.getId(), finalPayMonth);
                @SuppressWarnings("unchecked")
                List<AllowanceDeductionPreviewResponse> pRows = (List<AllowanceDeductionPreviewResponse>) previewResult.get("content");
                if (Boolean.TRUE.equals(previewResult.get("truncated"))) {
                    truncated = true;
                }
                if (pRows != null) {
                    for (AllowanceDeductionPreviewResponse pr : pRows) {
                        String key = pr.getEmpNo() + "_" + mv.getVariableName().trim().toLowerCase();
                        // If not already assigned in emp_allowance_deduction, add master calculated!
                        if (!assignedEmpVarKeys.contains(key) && !itemsMap.containsKey("M_" + key)) {
                            String vType = mv.getType() == 1 ? "Incentive" : "Deduction";
                            itemsMap.put("M_" + key, AllowanceDeductionReportItem.builder()
                                    .empNo(pr.getEmpNo())
                                    .empName(pr.getEmpName())
                                    .category(pr.getSalaryCategoryName())
                                    .department(pr.getDepartment())
                                    .division(pr.getDivision())
                                    .designation(pr.getDesignation())
                                    .branchName(pr.getBranchName())
                                    .branchId(pr.getBranchId())
                                    .gender(pr.getGender())
                                    .accommodation(pr.getAccommodation())
                                    .variableId(mv.getId())
                                    .variableName(mv.getVariableName())
                                    .amount(pr.getAmount())
                                    .variableType(vType)
                                    .payMonth(finalPayMonth)
                                    .calculationDetail(pr.getCalculationDetail())
                                    .source("MASTER_RULE")
                                    .build());
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("Could not calculate master preview for variable {}: {}", mv.getVariableName(), e.getMessage());
            }
        }

        // 4. Filter by variableType if requested
        List<AllowanceDeductionReportItem> items = new ArrayList<>(itemsMap.values());
        if (variableType != null && !variableType.isBlank() && !"ALL".equalsIgnoreCase(variableType)) {
            String vt = variableType.trim();
            items = items.stream()
                    .filter(i -> i.getVariableType().equalsIgnoreCase(vt))
                    .collect(Collectors.toList());
        }

        // 5. Sort by empNo asc, variableName asc
        items.sort(Comparator.comparing(AllowanceDeductionReportItem::getEmpNo, Comparator.nullsLast(String::compareTo))
                .thenComparing(AllowanceDeductionReportItem::getVariableName, Comparator.nullsLast(String::compareTo)));

        // Assign S.No
        int s = 1;
        for (AllowanceDeductionReportItem it : items) {
            it.setSno(s++);
        }

        // 6. Compute summary
        int totalRecords = items.size();
        int totalEmployees = (int) items.stream().map(AllowanceDeductionReportItem::getEmpNo).distinct().count();
        BigDecimal totalIncentives = BigDecimal.ZERO;
        BigDecimal totalDeductions = BigDecimal.ZERO;

        for (AllowanceDeductionReportItem it : items) {
            if ("Incentive".equalsIgnoreCase(it.getVariableType())) {
                totalIncentives = totalIncentives.add(it.getAmount() != null ? it.getAmount() : BigDecimal.ZERO);
            } else {
                totalDeductions = totalDeductions.add(it.getAmount() != null ? it.getAmount() : BigDecimal.ZERO);
            }
        }
        BigDecimal netAmount = totalIncentives.subtract(totalDeductions);

        return AllowanceDeductionReportResponse.builder()
                .payMonth(finalPayMonth)
                .totalRecords(totalRecords)
                .totalEmployees(totalEmployees)
                .totalIncentives(totalIncentives)
                .totalDeductions(totalDeductions)
                .netAmount(netAmount)
                .records(items)
                .truncated(truncated)
                .warning(truncated
                        ? "The employee list was larger than the report can scan in one run, so rule-calculated amounts (mess fee, bus fee, attendance reward) are incomplete. Narrow the filters (branch, division, department) and run it again."
                        : null)
                .build();
    }

    private boolean isMasterCalcVariable(String varName) {
        if (varName == null) return false;
        String n = varName.toLowerCase();
        return n.contains("mess fee") || n.contains("food deduction")
                || n.contains("bus fee") || n.contains("travel fee") || n.contains("travel deduction")
                || n.contains("attendance incentive") || n.contains("attendance reward");
    }
}
