package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.exception.ValidationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

/**
 * Decides whether an employee's attendance for a month can still be changed, and refuses when not.
 *
 * <h3>When a month is locked for an employee</h3>
 * <ol>
 *   <li><b>FINALIZED</b> — the monthly summary is finalized. Attendance edits must go through
 *       "revert the summary, edit, re-sync, finalize again", so the summary can never disagree with
 *       the daily records underneath it.</li>
 *   <li><b>PAYROLL</b> — the employee is in a payroll run for the month that was not reverted or
 *       failed. Salary has been (or is being) worked out on this attendance; changing a day now
 *       would make the paid days differ from the attendance on record. This lock is deliberately
 *       held from the moment the run exists, not only from approval: an edit between "computed" and
 *       "approved" would be approved against numbers nobody reviewed.</li>
 * </ol>
 *
 * <p>The checks are plain JDBC on purpose. The guard is called from Hibernate entity callbacks
 * ({@link AttendanceWriteListener}) in the middle of a flush; a JPQL query from there would trigger a
 * nested auto-flush. JDBC on the same connection sees the caller's own uncommitted changes too.</p>
 *
 * <p>Switch off with {@code app.attendance-lock.enabled=false} (for a one-off data repair only).</p>
 */
@Slf4j
@Service
public class AttendanceLockService {

    public enum Reason { NONE, FINALIZED, PAYROLL }

    public record LockStatus(boolean locked, Reason reason, String message) {
        public static final LockStatus OPEN = new LockStatus(false, Reason.NONE, null);
    }

    private final JdbcTemplate jdbc;
    private final boolean enabled;

    public AttendanceLockService(JdbcTemplate jdbc,
                                 @Value("${app.attendance-lock.enabled:true}") boolean enabled) {
        this.jdbc = jdbc;
        this.enabled = enabled;
    }

    /** The lock state of one employee's month. Never throws. */
    public LockStatus status(String empNo, int year, int month) {
        if (!enabled || empNo == null) return LockStatus.OPEN;

        List<String> summaryStatus = jdbc.queryForList(
                "SELECT status FROM emp_attend_monthly_summary "
              + "WHERE emp_no = ? AND summary_year = ? AND summary_month = ?",
                String.class, empNo, year, month);
        String period = String.format("%04d-%02d", year, month);

        // Payroll first: it is the stronger lock (the summary cannot even be reverted).
        Boolean inPayroll = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM payroll_run_entry e JOIN payroll_run r ON r.id = e.run_id "
              + "WHERE r.pay_month = ? AND e.emp_no = ? AND r.status NOT IN ('REVERTED', 'FAILED', 'DISCARDED'))",
                Boolean.class, period, empNo);
        if (Boolean.TRUE.equals(inPayroll)) {
            return new LockStatus(true, Reason.PAYROLL,
                    "Attendance for " + period + " is locked: employee [" + empNo + "] is in a payroll run for "
                  + "this month, so salary has been worked out on this attendance. Revert the payroll run "
                  + "first if it has to change.");
        }
        if (!summaryStatus.isEmpty() && "FINALIZED".equals(summaryStatus.get(0))) {
            return new LockStatus(true, Reason.FINALIZED,
                    "Attendance for " + period + " is finalized for employee [" + empNo + "]. Revert the "
                  + "monthly summary to draft before changing attendance, then re-sync and finalize again.");
        }
        return LockStatus.OPEN;
    }

    public LockStatus status(String empNo, LocalDate date) {
        return date == null ? LockStatus.OPEN : status(empNo, date.getYear(), date.getMonthValue());
    }

    /** @throws ValidationException when the employee's month containing {@code date} is locked. */
    public void assertEditable(String empNo, LocalDate date) {
        LockStatus s = status(empNo, date);
        if (s.locked()) throw new ValidationException(s.message());
    }

    /** Same, for every month a date range touches (a leave can span two months). */
    public void assertEditable(String empNo, LocalDate from, LocalDate to) {
        if (from == null) return;
        LocalDate end = to == null ? from : to;
        for (YearMonth ym = YearMonth.from(from); !ym.isAfter(YearMonth.from(end)); ym = ym.plusMonths(1)) {
            LockStatus s = status(empNo, ym.getYear(), ym.getMonthValue());
            if (s.locked()) throw new ValidationException(s.message());
        }
    }

    public boolean isEnabled() { return enabled; }
}
