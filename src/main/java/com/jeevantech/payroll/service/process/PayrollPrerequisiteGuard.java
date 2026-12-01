package com.jeevantech.payroll.service.process;

import com.jeevantech.payroll.exception.ValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.YearMonth;
import java.util.*;

/**
 * The one rule behind "nothing downstream of attendance until attendance is finalized".
 *
 * <p>Allowances/deductions, overtime pay, EL grants and payroll runs each call this before writing.
 * It applies only to months the guided process governs ({@link PayrollProcessPolicy}); months paid
 * before the process existed are not touched, so history stays editable-as-before and visible.</p>
 *
 * <p>Plain JDBC so it can be called from inside any service's transaction without side effects.</p>
 */
@Component
@RequiredArgsConstructor
public class PayrollPrerequisiteGuard {

    private final NamedParameterJdbcTemplate jdbc;
    private final PayrollProcessPolicy policy;

    /**
     * @param what a few words for the message, e.g. "allowances and deductions"
     * @throws ValidationException naming the employees whose attendance for the month is not finalized
     */
    public void assertAttendanceFinalized(String payMonth, Collection<String> empNos, String what) {
        if (payMonth == null || empNos == null || empNos.isEmpty() || !policy.isEnforced(payMonth)) return;
        YearMonth ym;
        try { ym = YearMonth.parse(payMonth); } catch (RuntimeException ex) { return; }

        Set<String> wanted = new LinkedHashSet<>(empNos);
        Set<String> finalized = new HashSet<>();
        List<String> all = new ArrayList<>(wanted);
        for (int i = 0; i < all.size(); i += 1000) {
            finalized.addAll(jdbc.queryForList(
                    "SELECT emp_no FROM emp_attend_monthly_summary WHERE summary_year = :y AND summary_month = :m "
                  + "AND status = 'FINALIZED' AND emp_no IN (:e)",
                    new MapSqlParameterSource("y", ym.getYear()).addValue("m", ym.getMonthValue())
                            .addValue("e", all.subList(i, Math.min(i + 1000, all.size()))), String.class));
        }
        List<String> missing = wanted.stream().filter(e -> !finalized.contains(e)).toList();
        if (!missing.isEmpty()) {
            String sample = String.join(", ", missing.stream().limit(8).toList()) + (missing.size() > 8 ? ", ..." : "");
            throw new ValidationException("Finalize attendance for " + payMonth + " before working on " + what
                    + ". Not finalized yet for " + missing.size() + " employee(s): " + sample
                    + ". Use the Payroll Process page (steps 2 and 3).");
        }
    }

    /**
     * Pay items (overtime pay, allowance/deduction lines) cannot change for an employee who is already in
     * a payroll run for the month: the run was computed from them. Revert or discard the run first.
     */
    public void assertNotInPayrollRun(String payMonth, Collection<String> empNos, String what) {
        if (payMonth == null || empNos == null || empNos.isEmpty() || !policy.isEnforced(payMonth)) return;
        List<String> all = new ArrayList<>(new LinkedHashSet<>(empNos));
        Set<String> inRun = new LinkedHashSet<>();
        for (int i = 0; i < all.size(); i += 1000) {
            inRun.addAll(jdbc.queryForList(
                    "SELECT DISTINCT e.emp_no FROM payroll_run_entry e JOIN payroll_run r ON r.id = e.run_id "
                  + "WHERE r.pay_month = :m AND r.status NOT IN ('REVERTED', 'FAILED', 'DISCARDED') AND e.emp_no IN (:e)",
                    new MapSqlParameterSource("m", payMonth).addValue("e", all.subList(i, Math.min(i + 1000, all.size()))),
                    String.class));
        }
        if (!inRun.isEmpty()) {
            String sample = String.join(", ", inRun.stream().limit(8).toList()) + (inRun.size() > 8 ? ", ..." : "");
            throw new ValidationException("Cannot change " + what + " for " + payMonth + ": " + inRun.size()
                    + " employee(s) are already in a payroll run (" + sample + "). Revert or discard the run first.");
        }
    }

    public void assertNotInPayrollRun(int year, int month, Collection<String> empNos, String what) {
        assertNotInPayrollRun(String.format("%04d-%02d", year, month), empNos, what);
    }

    public void assertAttendanceFinalized(String payMonth, String empNo, String what) {
        assertAttendanceFinalized(payMonth, empNo == null ? List.of() : List.of(empNo), what);
    }

    public void assertAttendanceFinalized(int year, int month, Collection<String> empNos, String what) {
        assertAttendanceFinalized(String.format("%04d-%02d", year, month), empNos, what);
    }

    /**
     * Employees (of those given) sitting in a live batch for the month. The stand-alone Run Payroll
     * page uses this to refuse a run that would cut across a batch the process is managing.
     */
    public Set<String> inLiveBatch(String payMonth, Collection<String> empNos) {
        Set<String> out = new LinkedHashSet<>();
        if (payMonth == null || empNos == null || empNos.isEmpty() || !policy.isEnforced(payMonth)) return out;
        List<String> all = new ArrayList<>(empNos);
        for (int i = 0; i < all.size(); i += 1000) {
            out.addAll(jdbc.queryForList(
                    "SELECT m.emp_no FROM payroll_batch_member m JOIN payroll_batch b ON b.id = m.batch_id "
                  + "WHERE m.pay_month = :m AND m.state = 'IN' AND b.status IN ('OPEN', 'RUN_CREATED') AND m.emp_no IN (:e)",
                    new MapSqlParameterSource("m", payMonth).addValue("e", all.subList(i, Math.min(i + 1000, all.size()))),
                    String.class));
        }
        return out;
    }
}
