package com.jeevantech.payroll.service.process.readiness;

import com.jeevantech.payroll.service.attendance.LeaveDayCounter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;

/**
 * The rules checked at Step 1, before anything is calculated.
 *
 * <p>The point of Step 1 is that HR learns about every problem once, at the start, instead of
 * stumbling on it at Step 5, 8 or 10. So these cover what would otherwise fail later: attendance that
 * still has open decisions, employee records that cannot be paid, missing bank or salary setup.</p>
 *
 * <p>Deliberately NOT here: "attendance is not synced / not finalized". That is the work of Steps 2
 * and 3, which fix it in one click; reporting it as a problem would only be noise.</p>
 */
@Configuration
@RequiredArgsConstructor
public class StandardReadinessChecks {

    private static final int CHUNK = 1000;
    private final NamedParameterJdbcTemplate jdbc;

    /**
     * Runs {@code sql} for the employees in chunks (an IN list has a practical limit). The query must
     * select {@code emp_no} first and accept {@code :e}, {@code :start} and {@code :end}.
     */
    private void forEachRow(ReadinessCheck.Context ctx, String sql, BiConsumer<String, java.sql.ResultSet> row) {
        for (int i = 0; i < ctx.empNos().size(); i += CHUNK) {
            List<String> part = ctx.empNos().subList(i, Math.min(i + CHUNK, ctx.empNos().size()));
            jdbc.query(sql, new MapSqlParameterSource("e", part)
                            .addValue("start", java.sql.Date.valueOf(ctx.monthStart()))
                            .addValue("end", java.sql.Date.valueOf(ctx.monthEnd()))
                            .addValue("month", ctx.payMonth()),
                    rs -> { row.accept(rs.getString(1), rs); });
        }
    }

    private static int count(java.sql.ResultSet rs, String col) {
        try { return rs.getInt(col); } catch (java.sql.SQLException e) { throw new IllegalStateException(e); }
    }

    private static String str(java.sql.ResultSet rs, String col) {
        try { return rs.getString(col); } catch (java.sql.SQLException e) { throw new IllegalStateException(e); }
    }

    // ── Attendance ───────────────────────────────────────────────────────────

    @Bean
    ReadinessCheck attendanceChecks() {
        return ReadinessCheck.of("Attendance", ctx -> {
            List<ReadinessIssue> out = new ArrayList<>();

            forEachRow(ctx,
                    "SELECT d.emp_no, COUNT(*) AS n FROM emp_attend_daily_summary d "
                  + "WHERE d.emp_no IN (:e) AND d.attend_date BETWEEN :start AND :end "
                  + "AND d.requires_action = TRUE AND d.is_resolved = FALSE GROUP BY d.emp_no",
                    (emp, rs) -> out.add(ReadinessIssue.blocker(emp, "Attendance", "UNRESOLVED_ANOMALY",
                            count(rs, "n") + " day(s) with an unresolved attendance anomaly", "/attendance/decide?emp=" + emp + "&month=" + ctx.payMonth())));

            forEachRow(ctx,
                    "SELECT s.emp_no, COUNT(*) AS n FROM emp_attend_decide_staging s "
                  + "WHERE s.emp_no IN (:e) AND s.attend_date BETWEEN :start AND :end AND s.decision = 'PENDING' "
                  + "GROUP BY s.emp_no",
                    (emp, rs) -> out.add(ReadinessIssue.blocker(emp, "Attendance", "PENDING_CORRECTION",
                            count(rs, "n") + " attendance correction(s) waiting for a decision", "/attendance/decide?emp=" + emp + "&month=" + ctx.payMonth())));

            forEachRow(ctx,
                    "SELECT l.emp_no, COUNT(*) AS n FROM emp_leave_request l "
                  + "WHERE l.emp_no IN (:e) AND l.status = 'PENDING' AND l.from_date <= :end AND l.to_date >= :start "
                  + "GROUP BY l.emp_no",
                    (emp, rs) -> out.add(ReadinessIssue.blocker(emp, "Attendance", "PENDING_LEAVE",
                            count(rs, "n") + " leave request(s) not yet approved or rejected", "/leave/approvals?emp=" + emp + "&month=" + ctx.payMonth())));

            forEachRow(ctx,
                    "SELECT m.emp_no, COUNT(*) AS n FROM emp_manual_punch_request m "
                  + "WHERE m.emp_no IN (:e) AND m.status = 'PENDING' AND m.attend_date BETWEEN :start AND :end "
                  + "GROUP BY m.emp_no",
                    (emp, rs) -> out.add(ReadinessIssue.blocker(emp, "Attendance", "PENDING_MANUAL_PUNCH",
                            count(rs, "n") + " manual punch request(s) waiting for approval",
                            "/attendance/manual-punch/approvals?emp=" + emp + "&month=" + ctx.payMonth())));

            forEachRow(ctx,
                    "SELECT o.emp_no, COUNT(*) AS n FROM emp_overtime o "
                  + "WHERE o.emp_no IN (:e) AND o.status = 'PENDING' AND o.overtime_date BETWEEN :start AND :end "
                  + "GROUP BY o.emp_no",
                    (emp, rs) -> out.add(ReadinessIssue.blocker(emp, "Attendance", "PENDING_OVERTIME",
                            count(rs, "n") + " overtime entr(ies) waiting for approval", "/overtime/approvals?emp=" + emp + "&month=" + ctx.payMonth())));

            return out;
        });
    }

    // ── Week off & holiday work ──────────────────────────────────────────────

    private static final DateTimeFormatter FULL_DAY = DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.ENGLISH);
    private static final String OFF_DAY_AREA = "Week off & holiday work";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH);

    /** One employee's worked off days in the month, gathered before the message is written. */
    private static final class OffDayWork {
        final List<LocalDate> weekOffs = new ArrayList<>();
        final List<LocalDate> holidays = new ArrayList<>();
        String weekOffDay;
        LocalDate joined;
    }

    /**
     * Employees who punched in on a week off or a holiday, so HR can look before the month is locked.
     * Warnings only: working an off day is legitimate, it just deserves a second look.
     */
    @Bean
    ReadinessCheck offDayWorkChecks() {
        return ReadinessCheck.of(OFF_DAY_AREA, ctx -> {
            Map<String, OffDayWork> byEmp = new LinkedHashMap<>();
            forEachRow(ctx,
                    "SELECT d.emp_no, d.attend_date, d.status, j.week_off_day, j.date_of_joining, "
                  + "EXISTS (SELECT 1 FROM master_holiday h WHERE h.branch_id = d.branch_id "
                  + "AND h.holiday_date = d.attend_date AND h.is_active = TRUE) AS is_holiday "
                  + "FROM emp_attend_daily_summary d LEFT JOIN emp_job_detail j ON j.emp_no = d.emp_no "
                  + "WHERE d.emp_no IN (:e) AND d.attend_date BETWEEN :start AND :end "
                  + "AND (d.first_in_time IS NOT NULL OR d.last_out_time IS NOT NULL OR d.status = 'HOLIDAY_WORKED') "
                  // keeps ordinary working days out of the result
                  + "AND (d.status IN ('WEEK_OFF', 'HOLIDAY', 'HOLIDAY_WORKED') "
                  + "OR POSITION(UPPER(TO_CHAR(d.attend_date, 'FMDay')) IN UPPER(j.week_off_day)) > 0 "
                  + "OR EXISTS (SELECT 1 FROM master_holiday h WHERE h.branch_id = d.branch_id "
                  + "AND h.holiday_date = d.attend_date AND h.is_active = TRUE)) "
                  + "ORDER BY d.emp_no, d.attend_date",
                    (emp, rs) -> {
                        try {
                            OffDayWork w = byEmp.computeIfAbsent(emp, k -> new OffDayWork());
                            w.weekOffDay = rs.getString("week_off_day");
                            java.sql.Date doj = rs.getDate("date_of_joining");
                            w.joined = doj == null ? null : doj.toLocalDate();
                            LocalDate date = rs.getDate("attend_date").toLocalDate();
                            String status = rs.getString("status");
                            // A holiday outranks a week off, as it does when attendance is marked.
                            if (rs.getBoolean("is_holiday") || "HOLIDAY".equals(status) || "HOLIDAY_WORKED".equals(status)) {
                                w.holidays.add(date);
                            } else if ("WEEK_OFF".equals(status) || LeaveDayCounter.isWeekOff(date, w.weekOffDay)) {
                                w.weekOffs.add(date);
                            }
                        } catch (java.sql.SQLException e) {
                            throw new IllegalStateException(e);
                        }
                    });

            List<ReadinessIssue> out = new ArrayList<>();
            byEmp.forEach((emp, w) -> {
                String fix = "/attendance/details/" + emp + "?month=" + ctx.payMonth();
                if (!w.weekOffs.isEmpty()) {
                    out.add(ReadinessIssue.warning(emp, OFF_DAY_AREA, "WORKED_WEEK_OFF",
                            weekOffMessage(ctx.month(), LocalDate.now(), w.joined, w.weekOffDay, w.weekOffs, w.holidays), fix));
                }
                if (!w.holidays.isEmpty()) {
                    out.add(ReadinessIssue.warning(emp, OFF_DAY_AREA, "WORKED_HOLIDAY", holidayMessage(w.holidays), fix));
                }
            });
            return out;
        });
    }

    /**
     * "Took 2 of 4 week off(s), worked on 06 Dec, 13 Dec."
     * The total counts only week offs that have arrived and fall on or after the joining date.
     */
    static String weekOffMessage(YearMonth month, LocalDate today, LocalDate joined, String weekOffDay,
                                 List<LocalDate> workedWeekOffs, List<LocalDate> workedHolidays) {
        long scheduled = month.atDay(1).datesUntil(month.atEndOfMonth().plusDays(1))
                .filter(d -> !d.isAfter(today) && (joined == null || !d.isBefore(joined)))
                .filter(d -> LeaveDayCounter.isWeekOff(d, weekOffDay) && !workedHolidays.contains(d))
                .count();
        long total = Math.max(scheduled, workedWeekOffs.size());
        return "Took " + (total - workedWeekOffs.size()) + " of " + total + " week off(s), worked on "
                + days(workedWeekOffs) + ".";
    }

    static String holidayMessage(List<LocalDate> workedHolidays) {
        return "Worked on " + workedHolidays.size() + " holiday(s): " + days(workedHolidays) + ".";
    }

    private static String days(List<LocalDate> dates) {
        return dates.stream().map(DAY::format).collect(Collectors.joining(", "));
    }

    /** Employees who join after the pay month ends: they belong to a later month, never to this one. */
    private Map<String, String> lateJoiners(ReadinessCheck.Context ctx) {
        Map<String, String> out = new HashMap<>();
        forEachRow(ctx, "SELECT j.emp_no, TO_CHAR(j.date_of_joining, 'DD Mon YYYY') AS doj FROM emp_job_detail j "
                + "WHERE j.emp_no IN (:e) AND j.date_of_joining > :end", (emp, rs) -> out.put(emp, str(rs, "doj")));
        return out;
    }

    // ── Employee record ──────────────────────────────────────────────────────

    @Bean
    ReadinessCheck employeeRecordChecks() {
        return ReadinessCheck.of("Employee record", ctx -> {
            List<ReadinessIssue> out = new ArrayList<>();
            Set<String> seen = new HashSet<>();

            lateJoiners(ctx).forEach((emp, doj) -> out.add(ReadinessIssue.blocker(emp, "Employee record", "JOINS_AFTER_MONTH",
                    "Joins on " + doj + ", after " + ctx.payMonth() + ": not part of this month. Hold back; include in the month they join.",
                    "/employee/view/" + emp)));

            forEachRow(ctx,
                    "SELECT e.emp_no, e.status AS emp_status, j.emp_no AS job_emp, j.branch_id AS branch_id, "
                  + "j.date_of_joining AS doj, j.salary_category_fk AS sal_cat "
                  + "FROM emp_master e LEFT JOIN emp_job_detail j ON j.emp_no = e.emp_no WHERE e.emp_no IN (:e)",
                    (emp, rs) -> {
                        seen.add(emp);
                        String status = str(rs, "emp_status");
                        if (status == null || !"ACTIVE".equalsIgnoreCase(status)) {
                            out.add(ReadinessIssue.blocker(emp, "Employee record", "NOT_ACTIVE",
                                    "Employee status is " + status + ", not ACTIVE", "/employee/view/" + emp));
                        }
                        if (str(rs, "job_emp") == null) {
                            out.add(ReadinessIssue.blocker(emp, "Employee record", "NO_JOB_DETAIL",
                                    "No job detail (branch, joining date, salary category)", "/employee/view/" + emp));
                            return;
                        }
                        if (str(rs, "branch_id") == null) {
                            out.add(ReadinessIssue.blocker(emp, "Employee record", "NO_BRANCH",
                                    "No branch assigned", "/employee/view/" + emp));
                        }
                        if (str(rs, "doj") == null) {
                            out.add(ReadinessIssue.blocker(emp, "Employee record", "NO_JOINING_DATE",
                                    "No date of joining", "/employee/view/" + emp));
                        }
                        if (str(rs, "sal_cat") == null) {
                            out.add(ReadinessIssue.blocker(emp, "Employee record", "NO_SALARY_CATEGORY",
                                    "No salary category", "/employee/view/" + emp));
                        }
                    });
            for (String emp : ctx.empNos()) {
                if (!seen.contains(emp)) {
                    out.add(ReadinessIssue.blocker(emp, "Employee record", "NOT_FOUND", "Employee record not found", "/employee/view/" + emp));
                }
            }
            return out;
        });
    }

    // ── Bank & payment ───────────────────────────────────────────────────────

    @Bean
    ReadinessCheck bankChecks() {
        return ReadinessCheck.of("Bank & payment", ctx -> {
            List<ReadinessIssue> out = new ArrayList<>();
            Set<String> withPrimary = new HashSet<>();
            Set<String> late = lateJoiners(ctx).keySet();

            forEachRow(ctx,
                    "SELECT b.emp_no, COUNT(*) AS n FROM emp_bank_detail b "
                  + "WHERE b.emp_no IN (:e) AND b.is_primary = TRUE AND COALESCE(TRIM(b.ac_no), '') <> '' "
                  + "GROUP BY b.emp_no",
                    (emp, rs) -> {
                        withPrimary.add(emp);
                        if (count(rs, "n") > 1) {
                            out.add(ReadinessIssue.blocker(emp, "Bank & payment", "MULTIPLE_PRIMARY_BANK",
                                    count(rs, "n") + " bank accounts are marked primary; salary cannot tell which to pay",
                                    "/employee/view/" + emp));
                        }
                    });
            for (String emp : ctx.empNos()) {
                if (!withPrimary.contains(emp) && !late.contains(emp)) {
                    out.add(ReadinessIssue.warning(emp, "Bank & payment", "NO_PRIMARY_BANK",
                            "No bank account on file: will be paid in cash. Add a primary bank account if they should be paid by bank.",
                            "/employee/view/" + emp));
                }
            }
            return out;
        });
    }

    // ── Salary setup ─────────────────────────────────────────────────────────

    @Bean
    ReadinessCheck salarySetupChecks() {
        return ReadinessCheck.of("Salary setup", ctx -> {
            List<ReadinessIssue> out = new ArrayList<>();
            Set<String> hasActive = new HashSet<>();
            Set<String> late = lateJoiners(ctx).keySet();

            forEachRow(ctx,
                    "SELECT a.emp_no FROM salary_assignment a WHERE a.emp_no IN (:e) AND a.status = 'ACTIVE' "
                  + "AND a.effective_date <= :end AND (a.effective_to IS NULL OR a.effective_to >= :start)",
                    (emp, rs) -> hasActive.add(emp));

            // Only revisions that apply to this month or earlier; a later one does not hold this run up.
            Map<String, LocalDate> pending = new HashMap<>();
            forEachRow(ctx,
                    "SELECT a.emp_no, MIN(a.effective_date) AS eff FROM salary_assignment a WHERE a.emp_no IN (:e) "
                  + "AND a.status IN ('PENDING', 'PENDING_APPROVAL') AND a.effective_date <= :end GROUP BY a.emp_no",
                    (emp, rs) -> pending.put(emp, LocalDate.parse(str(rs, "eff"))));

            for (String emp : ctx.empNos()) {
                if (late.contains(emp)) continue;
                if (pending.containsKey(emp)) {
                    out.add(ReadinessIssue.blocker(emp, "Salary setup", "SALARY_ASSIGNMENT_PENDING",
                            "A salary revision effective " + pending.get(emp).format(FULL_DAY)
                            + " is waiting for approval. Approve, reject or delete it.", "/salary/assignment/approvals?emp=" + emp + "&month=" + ctx.payMonth()));
                }
                if (!hasActive.contains(emp)) {
                    out.add(ReadinessIssue.blocker(emp, "Salary setup", "NO_SALARY_ASSIGNMENT",
                            "No active salary assignment covering " + ctx.payMonth(), "/salary/assignment?emp=" + emp + "&month=" + ctx.payMonth()));
                }
            }
            return out;
        });
    }

    // ── Conflicts ────────────────────────────────────────────────────────────

    @Bean
    ReadinessCheck conflictChecks() {
        return ReadinessCheck.of("Conflicts", ctx -> {
            List<ReadinessIssue> out = new ArrayList<>();
            forEachRow(ctx,
                    "SELECT e.emp_no, r.id AS run_id, r.status AS run_status FROM payroll_run_entry e "
                  + "JOIN payroll_run r ON r.id = e.run_id "
                  + "WHERE e.emp_no IN (:e) AND r.pay_month = :month AND r.status NOT IN ('REVERTED', 'FAILED', 'DISCARDED')",
                    (emp, rs) -> out.add(ReadinessIssue.blocker(emp, "Conflicts", "ALREADY_IN_RUN",
                            "Already in payroll run #" + str(rs, "run_id") + " (" + str(rs, "run_status") + ") for "
                          + ctx.payMonth(), "/salary/payroll-runs")));
            return out;
        });
    }
}
