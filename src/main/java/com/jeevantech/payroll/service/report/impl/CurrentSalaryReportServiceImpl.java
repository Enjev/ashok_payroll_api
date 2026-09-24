package com.jeevantech.payroll.service.report.impl;

import com.jeevantech.payroll.dto.response.report.CurrentSalaryDetailItem;
import com.jeevantech.payroll.dto.response.report.CurrentSalaryReportResponse;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
import com.jeevantech.payroll.repository.master.MasterVariableRepository;
import com.jeevantech.payroll.repository.salary.CurrentSalaryReportRepository;
import com.jeevantech.payroll.repository.salary.SalaryAssignmentVariableRepository;
import com.jeevantech.payroll.repository.salary.projection.CurrentSalaryReportRowProjection;
import com.jeevantech.payroll.service.report.CurrentSalaryReportService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;

@Service
@RequiredArgsConstructor
@Slf4j
public class CurrentSalaryReportServiceImpl implements CurrentSalaryReportService {

    private final MasterVariableRepository masterVariableRepository;
    private final CurrentSalaryReportRepository currentSalaryReportRepository;
    private final SalaryAssignmentVariableRepository salaryAssignmentVariableRepository;

    @Override
    @Transactional(readOnly = true)
    public CurrentSalaryReportResponse getCurrentSalaryReport(
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer designationId,
            Integer salaryCategoryId,
            String grade,
            String searchTerm) {

        // 1. Fetch dynamic master variables of type 0 (Salary)
        List<MasterVariable> masterVars = masterVariableRepository.findByTypeAndStatus(0, 1);
        List<String> masterVarNames = new ArrayList<>();
        for (MasterVariable mv : masterVars) {
            if (mv.getVariableName() != null && !mv.getVariableName().trim().isEmpty()) {
                masterVarNames.add(mv.getVariableName().trim());
            }
        }
        if (!masterVarNames.contains("Basic")) masterVarNames.add(0, "Basic");
        if (!masterVarNames.contains("DA")) masterVarNames.add(1, "DA");
        if (!masterVarNames.contains("HRA")) masterVarNames.add(2, "HRA");
        if (!masterVarNames.contains("WA")) masterVarNames.add(3, "WA");

        // Normalize filter parameters
        if (grade != null) {
            grade = grade.trim();
            if (grade.isEmpty() || "ALL".equalsIgnoreCase(grade)) {
                grade = null;
            }
        }
        if (searchTerm != null) {
            searchTerm = searchTerm.trim();
            if (searchTerm.isEmpty()) {
                searchTerm = null;
            }
        }

        // 2. Fetch employee current salary assignments and grade details via Projection
        List<CurrentSalaryReportRowProjection> rawList = currentSalaryReportRepository.findCurrentSalaryReport(
                branchId, divisionId, departmentId, designationId, salaryCategoryId, grade, searchTerm);

        // 3. Batch fetch variables for all active salary assignments
        Set<Long> saIds = new HashSet<>();
        for (CurrentSalaryReportRowProjection row : rawList) {
            if (row.getSaId() != null) {
                saIds.add(row.getSaId());
            }
        }

        Map<Long, Map<String, BigDecimal>> saVariablesMap = new HashMap<>();
        if (!saIds.isEmpty()) {
            List<SalaryAssignmentVariable> variables = salaryAssignmentVariableRepository.findByAssignment_IdIn(saIds);
            for (SalaryAssignmentVariable v : variables) {
                if (v.getAssignment() != null && v.getAssignment().getId() != null && v.getVariableName() != null) {
                    Long asgId = v.getAssignment().getId();
                    String varName = v.getVariableName().trim();
                    BigDecimal amount = v.getCalculatedAmount() != null ? v.getCalculatedAmount() : BigDecimal.ZERO;
                    saVariablesMap.computeIfAbsent(asgId, k -> new HashMap<>()).put(varName, amount);
                }
            }
        }

        // 4. Assemble records
        List<CurrentSalaryDetailItem> items = new ArrayList<>();
        for (CurrentSalaryReportRowProjection row : rawList) {
            Long saId = row.getSaId();
            BigDecimal saBasic = row.getSaBasic();
            BigDecimal egaTotal = row.getEgaTotal();
            BigDecimal egaIncrement = row.getEgaIncrement();

            Map<String, BigDecimal> varMap = saId != null ? saVariablesMap.getOrDefault(saId, Collections.emptyMap()) : Collections.emptyMap();

            BigDecimal basic = BigDecimal.ZERO;
            if (varMap.containsKey("Basic")) {
                basic = varMap.get("Basic");
            } else if (saBasic != null) {
                basic = saBasic;
            } else if (egaTotal != null) {
                basic = egaTotal;
            }

            BigDecimal da = varMap.getOrDefault("DA", BigDecimal.ZERO);
            BigDecimal hra = varMap.getOrDefault("HRA", BigDecimal.ZERO);
            BigDecimal wa = varMap.getOrDefault("WA", BigDecimal.ZERO);

            BigDecimal other = BigDecimal.ZERO;
            for (Map.Entry<String, BigDecimal> entry : varMap.entrySet()) {
                String name = entry.getKey();
                if (!name.equalsIgnoreCase("Basic") && !name.equalsIgnoreCase("DA") && !name.equalsIgnoreCase("HRA") && !name.equalsIgnoreCase("WA")) {
                    if (entry.getValue() != null) {
                        other = other.add(entry.getValue());
                    }
                }
            }
            if (varMap.isEmpty() && egaIncrement != null) {
                other = other.add(egaIncrement);
            }

            BigDecimal waAndOther = wa.add(other);
            BigDecimal total = basic.add(da).add(hra).add(waAndOther);
            if (total.compareTo(BigDecimal.ZERO) == 0 && egaTotal != null) {
                total = egaTotal;
            }

            items.add(CurrentSalaryDetailItem.builder()
                    .empNo(row.getEmpNo())
                    .empName(row.getEmpName())
                    .department(row.getDepartment())
                    .division(row.getDivision())
                    .designation(row.getDesignation())
                    .salaryCategory(row.getSalaryCategory())
                    .branchId(row.getBranchId())
                    .branchName(row.getBranchName())
                    .grade(row.getGrade())
                    .dos(row.getDos())
                    .doj(row.getDoj())
                    .basic(basic)
                    .da(da)
                    .hra(hra)
                    .waAndOther(waAndOther)
                    .total(total)
                    .variables(new HashMap<>(varMap))
                    .build());
        }

        return CurrentSalaryReportResponse.builder()
                .masterVariables(masterVarNames)
                .records(items)
                .build();
    }
}
