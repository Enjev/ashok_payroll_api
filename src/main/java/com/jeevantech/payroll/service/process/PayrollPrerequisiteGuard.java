package com.jeevantech.payroll.service.process;

import com.jeevantech.payroll.exception.ValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * The one rule behind "nothing downstream of attendance until attendance is finalized".
 *
 * <p>Allowances/deductions, overtime pay, EL grants and payroll runs each call this before writing.
 * The finalized-attendance rule applies only to months the guided process governs
 * ({@link PayrollProcessPolicy}). The lock on records already in a payroll run applies to every month.</p>
 *
 * <p>Plain JDBC so it can be called from inside any service's transaction without side effects.</p>
 */
@Component
@RequiredArgsConstructor
public class PayrollPrerequisiteGuard {

    private static final DateTimeFormatter MONTH_NAME = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DAY_NAME = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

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
     * Applies to every month, including those paid before the guided process started.
     */
    public void assertNotInPayrollRun(String payMonth, Collection<String> empNos, String what) {
        Set<String> inRun = inPayrollRun(payMonth, empNos);
        if (!inRun.isEmpty()) {
            String sample = String.join(", ", inRun.stream().limit(8).toList()) + (inRun.size() > 8 ? ", ..." : "");
            throw new ValidationException("Cannot change " + what + " for " + payMonth + ": " + inRun.size()
                    + " employee(s) are already in a payroll run (" + sample + "). Revert or discard the run first.");
        }
    }

    /** Employees (of those given) who are in a payroll run for the month that was not reverted or dropped. */
    public Set<String> inPayrollRun(String payMonth, Collection<String> empNos) {
        Set<String> inRun = new LinkedHashSet<>();
        if (payMonth == null || empNos == null || empNos.isEmpty()) return inRun;
        List<String> all = new ArrayList<>(new LinkedHashSet<>(empNos));
        for (int i = 0; i < all.size(); i += 1000) {
            inRun.addAll(jdbc.queryForList(
                    "SELECT DISTINCT e.emp_no FROM payroll_run_entry e JOIN payroll_run r ON r.id = e.run_id "
                  + "WHERE r.pay_month = :m AND r.status NOT IN ('REVERTED', 'FAILED', 'DISCARDED') AND e.emp_no IN (:e)",
                    new MapSqlParameterSource("m", payMonth).addValue("e", all.subList(i, Math.min(i + 1000, all.size()))),
                    String.class));
        }
        return inRun;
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
     * Refuse only while the month's run is still open (calculated or approved, not yet published). For
     * records that publishing itself writes to, such as loan instalments: a change in that window would
     * not match what the run deducted, while after publishing they carry on as normal.
     */
    public void assertNotInUnpublishedRun(String payMonth, String empNo, String what) {
        if (payMonth == null || empNo == null) return;
        Integer open = jdbc.queryForObject(
                "SELECT COUNT(*) FROM payroll_run_entry e JOIN payroll_run r ON r.id = e.run_id "
              + "WHERE r.pay_month = :m AND e.emp_no = :e "
              + "AND r.status NOT IN ('PUBLISHED', 'REVERTED', 'FAILED', 'DISCARDED')",
                new MapSqlParameterSource("m", payMonth).addValue("e", empNo), Integer.class);
        if (open != null && open > 0) {
            throw new ValidationException("Cannot change " + what + " for " + empNo + ": the " + payMonth
                    + " payroll run is calculated but not published. Publish it, or discard it, first.");
        }
    }

    /**
     * For records that cover a period (shift roster, travel, salary assignment): refuse when the employee
     * is in a payroll run for any month the period touches. A null {@code to} means open-ended.
     */
    public void assertNoRunBetween(String empNo, LocalDate from, LocalDate to, String what) {
        String month = firstRunMonth(empNo, from, to);
        if (month != null) {
            throw new ValidationException("Cannot change " + what + " for " + empNo + ": " + month
                    + " is already in a payroll run. Revert or discard the run first, or make the change "
                    + "start after that month.");
        }
    }

    /** Refuses only if a day that is added to or taken from the period falls in a payroll run month. */
    public void assertPeriodChangeNotInRun(String empNo, LocalDate oldFrom, LocalDate oldTo,
                                           LocalDate newFrom, LocalDate newTo, String what) {
        if (!Objects.equals(oldFrom, newFrom)) {
            LocalDate earlier = oldFrom.isBefore(newFrom) ? oldFrom : newFrom;
            LocalDate later = oldFrom.isBefore(newFrom) ? newFrom : oldFrom;
            assertNoRunBetween(empNo, earlier, later.minusDays(1), what);
        }
        if (!Objects.equals(oldTo, newTo)) {
            LocalDate earlier = oldTo == null ? newTo : newTo == null || oldTo.isBefore(newTo) ? oldTo : newTo;
            LocalDate later = oldTo == null || newTo == null ? null : oldTo.isBefore(newTo) ? newTo : oldTo;
            assertNoRunBetween(empNo, earlier.plusDays(1), later, what);
        }
    }

    public boolean hasRunBetween(String empNo, LocalDate from, LocalDate to) {
        return firstRunMonth(empNo, from, to) != null;
    }

    private String firstRunMonth(String empNo, LocalDate from, LocalDate to) {
        if (empNo == null || from == null || (to != null && to.isBefore(from))) return null;
        List<String> months = jdbc.queryForList(
                "SELECT r.pay_month FROM payroll_run_entry e JOIN payroll_run r ON r.id = e.run_id "
              + "WHERE e.emp_no = :e AND r.pay_month >= :f AND r.pay_month <= :t "
              + "AND r.status NOT IN ('REVERTED', 'FAILED', 'DISCARDED') ORDER BY r.pay_month LIMIT 1",
                new MapSqlParameterSource("e", empNo).addValue("f", YearMonth.from(from).toString())
                        .addValue("t", to == null ? "9999-12" : YearMonth.from(to).toString()),
                String.class);
        return months.isEmpty() ? null : months.get(0);
    }

    /** For a branch-wide dated record (a holiday): refuse once anyone in the branch is in that month's run. */
    public void assertNoRunForBranch(Integer branchId, LocalDate date, String what) {
        if (branchId == null || date == null) return;
        String payMonth = YearMonth.from(date).toString();
        Integer inRun = jdbc.queryForObject(
                "SELECT COUNT(*) FROM payroll_run_entry e JOIN payroll_run r ON r.id = e.run_id "
              + "JOIN emp_job_detail jd ON jd.emp_no = e.emp_no "
              + "WHERE r.pay_month = :m AND jd.branch_id = :b AND r.status NOT IN ('REVERTED', 'FAILED', 'DISCARDED')",
                new MapSqlParameterSource("m", payMonth).addValue("b", branchId), Integer.class);
        if (inRun != null && inRun > 0) {
            throw new ValidationException("Cannot change " + what + " for " + payMonth
                    + ": this branch already has a payroll run for that month. Revert or discard the run first.");
        }
    }

    /**
     * A salary revision can only take effect after the last month the employee has been run for: the new
     * salary is never applied backwards onto a payroll that already exists.
     */
    public void assertSalaryEffectiveAfterRuns(String empNo, LocalDate effectiveDate) {
        if (empNo == null || effectiveDate == null) return;
        List<String> months = jdbc.queryForList(
                "SELECT r.pay_month FROM payroll_run_entry e JOIN payroll_run r ON r.id = e.run_id "
              + "WHERE e.emp_no = :e AND r.pay_month >= :f "
              + "AND r.status NOT IN ('REVERTED', 'FAILED', 'DISCARDED') ORDER BY r.pay_month DESC LIMIT 1",
                new MapSqlParameterSource("e", empNo).addValue("f", YearMonth.from(effectiveDate).toString()),
                String.class);
        if (!months.isEmpty()) {
            YearMonth last = YearMonth.parse(months.get(0));
            throw new ValidationException(last.format(MONTH_NAME) + " payroll has already run for employee " + empNo
                    + ". The effective from date must be " + last.plusMonths(1).atDay(1).format(DAY_NAME) + " or later.");
        }
    }

    /** A run cannot be made while a salary revision that applies to its month is still waiting for approval. */
    public void assertNoPendingSalaryRevision(String payMonth, Collection<String> empNos) {
        if (payMonth == null || empNos == null || empNos.isEmpty()) return;
        LocalDate monthEnd = YearMonth.parse(payMonth).atEndOfMonth();
        List<String> all = new ArrayList<>(new LinkedHashSet<>(empNos));
        Set<String> pending = new LinkedHashSet<>();
        for (int i = 0; i < all.size(); i += 1000) {
            pending.addAll(jdbc.queryForList(
                    "SELECT DISTINCT a.emp_no FROM salary_assignment a WHERE a.emp_no IN (:e) "
                  + "AND a.status IN ('PENDING', 'PENDING_APPROVAL') AND a.effective_date <= :end",
                    new MapSqlParameterSource("e", all.subList(i, Math.min(i + 1000, all.size())))
                            .addValue("end", java.sql.Date.valueOf(monthEnd)),
                    String.class));
        }
        if (!pending.isEmpty()) {
            String sample = String.join(", ", pending.stream().limit(8).toList()) + (pending.size() > 8 ? ", ..." : "");
            throw new ValidationException(pending.size() + " employee(s) have a salary revision for " + payMonth
                    + " waiting for approval (" + sample + "). Approve, reject or delete it first.");
        }
    }

    /** Employees in the run whose salary for that month has been marked paid. */
    public int paidEmployeesInRun(Long runId) {
        Integer paid = jdbc.queryForObject(
                "SELECT COUNT(DISTINCT d.emp_no) FROM payment_distribution d "
              + "JOIN payroll_run_entry e ON e.emp_no = d.emp_no JOIN payroll_run r ON r.id = e.run_id "
              + "WHERE r.id = :r AND d.earning_period = r.pay_month "
              + "AND d.earnings_type = 'SALARY' AND d.status = 'PAID'",
                new MapSqlParameterSource("r", runId), Integer.class);
        return paid == null ? 0 : paid;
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
