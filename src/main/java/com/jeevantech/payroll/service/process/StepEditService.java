package com.jeevantech.payroll.service.process;

import com.jeevantech.payroll.dto.request.salary.AssignEmployeesRequest;
import com.jeevantech.payroll.dto.salary.overtime.OvertimeCalculationRequest;
import com.jeevantech.payroll.dto.salary.overtime.OvertimePayoutRequest;
import com.jeevantech.payroll.dto.salary.overtime.OvertimeSaveRequest;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.service.process.ProcessViews.BatchView;
import com.jeevantech.payroll.service.process.ProcessViews.StepView;
import com.jeevantech.payroll.service.salary.AllowanceDeductionService;
import com.jeevantech.payroll.service.salary.OvertimeCalculationService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.*;

/**
 * Edits made from inside the process page, so nobody has to leave it. Each one is the same call the
 * old page makes (so the same checks run: attendance must be finalized, the payroll locks apply),
 * wrapped with the batch's own rules: only the batch's employees, only while the step is the one
 * being worked on, and never once a run exists.
 *
 * <p>Deliberately not {@code @Transactional}: the wrapped services manage their own transactions and
 * this class only validates and delegates.</p>
 */
@Service
@RequiredArgsConstructor
public class StepEditService {

    public record VariableOption(int id, String name) {}
    public record AddItems(Integer variableId, BigDecimal amount, List<String> empNos) {}
    public record OvertimeOptions(String rateMultiplier) {}

    private final BatchStore store;
    private final PayrollProcessService process;
    private final NamedParameterJdbcTemplate jdbc;
    private final AllowanceDeductionService allowanceDeduction;
    private final OvertimeCalculationService overtime;

    /** master_variable.type: 1 = incentive, 2 = deduction. */
    private static int variableTypeCode(String stepKey) {
        return switch (stepKey) {
            case ProcessSteps.INCENTIVES -> 1;
            case ProcessSteps.ALLOWANCE_DEDUCTION -> 2;
            default -> throw new ValidationException("This step has no items to add");
        };
    }

    private static String variableTypeName(String stepKey) {
        return ProcessSteps.INCENTIVES.equals(stepKey) ? "INCENTIVE" : "DEDUCTION";
    }

    /** Throws unless this step of this batch may be changed right now. */
    private BatchStore.Batch requireEditable(long batchId, String stepKey) {
        BatchStore.Batch b = store.findBatch(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollBatch", "id", batchId));
        BatchView v = process.view(batchId);
        if (!"OPEN".equals(b.status()) || v.membershipFrozen()) {
            throw new ValidationException("This batch is frozen (a payroll run exists or it is closed), so this cannot be changed.");
        }
        StepView s = v.steps().stream().filter(x -> x.key().equals(stepKey)).findFirst()
                .orElseThrow(() -> new ValidationException("Unknown step"));
        switch (s.status()) {
            case "LOCKED" -> throw new ValidationException(s.lockedReason() != null ? s.lockedReason() : "Finish the earlier steps first.");
            case "DONE", "NOT_APPLICABLE" -> throw new ValidationException("This step is already confirmed. Reopen it to change it.");
            default -> { }
        }
        return b;
    }

    private List<String> requireMembers(long batchId, List<String> empNos) {
        if (empNos == null || empNos.isEmpty()) throw new ValidationException("Choose at least one employee");
        Set<String> live = new HashSet<>(store.liveMemberEmpNos(batchId));
        for (String e : empNos) {
            if (!live.contains(e)) throw new ValidationException("Employee " + e + " is not in this batch");
        }
        return new ArrayList<>(new LinkedHashSet<>(empNos));
    }

    public List<VariableOption> variables(String stepKey) {
        int type = variableTypeCode(stepKey);
        List<VariableOption> out = new ArrayList<>();
        jdbc.query("SELECT id, variable_name FROM master_variable WHERE type = :t AND status = 1 ORDER BY variable_name",
                new MapSqlParameterSource("t", type), rs -> { out.add(new VariableOption(rs.getInt(1), rs.getString(2))); });
        return out;
    }

    public Map<String, Object> addItems(long batchId, String stepKey, AddItems req, String actor) {
        BatchStore.Batch b = requireEditable(batchId, stepKey);
        if (req == null || req.variableId() == null) throw new ValidationException("Choose what to add");
        if (req.amount() == null || req.amount().signum() <= 0) throw new ValidationException("Amount must be greater than 0");
        List<String> emps = requireMembers(batchId, req.empNos());
        String name = jdbc.query("SELECT variable_name FROM master_variable WHERE id = :i AND type = :t AND status = 1",
                new MapSqlParameterSource("i", req.variableId()).addValue("t", variableTypeCode(stepKey)),
                rs -> rs.next() ? rs.getString(1) : null);
        if (name == null) throw new ValidationException("That item is not available for this step");
        YearMonth ym = YearMonth.parse(b.payMonth());
        AssignEmployeesRequest r = AssignEmployeesRequest.builder()
                .variableType(variableTypeName(stepKey)).variableName(name).variableId(req.variableId())
                .amount(req.amount()).effectiveFromDate(ym.atDay(1)).payMonth(b.payMonth())
                .employees(emps.stream().map(e -> AssignEmployeesRequest.EmployeeAssignmentRequest.builder()
                        .empNo(e).amount(req.amount()).build()).toList())
                .build();
        Map<String, Object> res = allowanceDeduction.assignEmployees(r);
        store.event(batchId, stepKey, "ITEM_ADDED", name + " " + req.amount() + " for " + emps.size() + " employee(s)", actor);
        return res;
    }

    public void removeItem(long batchId, String stepKey, int assignId, String empNo, String actor) {
        BatchStore.Batch b = requireEditable(batchId, stepKey);
        requireMembers(batchId, List.of(empNo));
        // Only a line made for this month can be removed here. A recurring line (no month) also
        // applies to other months, so it must be changed on its own page.
        Boolean forThisMonth = jdbc.query("SELECT pay_month FROM emp_allowance_deduction WHERE assign_id = :a AND emp_no = :e",
                new MapSqlParameterSource("a", assignId).addValue("e", empNo),
                rs -> rs.next() ? b.payMonth().equals(rs.getString(1)) : null);
        if (forThisMonth == null) throw new ResourceNotFoundException("Allowance/deduction line", "assignId", assignId);
        if (!forThisMonth) throw new ValidationException("This line applies to other months too. Change it on the Allowances & deductions page.");
        allowanceDeduction.removeEmployeeFromAssignment(assignId, empNo);
        store.event(batchId, stepKey, "ITEM_REMOVED", "Line " + assignId + " for " + empNo, actor);
    }

    /** Pulls overtime from attendance and requests, applies the rate, and saves it, for the batch only. */
    public int calculateOvertime(long batchId, OvertimeOptions opt, String actor) {
        BatchStore.Batch b = requireEditable(batchId, ProcessSteps.OVERTIME);
        List<String> emps = store.liveMemberEmpNos(batchId);
        Integer companyId = jdbc.query("SELECT MIN(company_id) FROM master_company",
                rs -> rs.next() ? (Integer) rs.getObject(1) : null);
        if (companyId == null) throw new ValidationException("No company is set up");
        YearMonth ym = YearMonth.parse(b.payMonth());
        String mult = opt != null && opt.rateMultiplier() != null && !opt.rateMultiplier().isBlank()
                ? opt.rateMultiplier().trim() : null;

        int synced = overtime.calculateOrSyncOvertime(OvertimeCalculationRequest.builder()
                .companyId(companyId).calculationYear(ym.getYear()).calculationMonth(ym.getMonthValue())
                .empNos(emps).rateMultiplierOverride(mult).build());
        overtime.calculateSelectedPayout(OvertimePayoutRequest.builder()
                .companyId(companyId).calculationYear(ym.getYear()).calculationMonth(ym.getMonthValue())
                .empNos(emps).rateMultiplier(mult).build());
        overtime.saveCalculatedOvertime(OvertimeSaveRequest.builder()
                .companyId(companyId).calculationYear(ym.getYear()).calculationMonth(ym.getMonthValue())
                .empNos(emps).build());
        store.event(batchId, ProcessSteps.OVERTIME, "OVERTIME_CALCULATED",
                synced + " employee(s) calculated and saved", actor);
        return synced;
    }
}
