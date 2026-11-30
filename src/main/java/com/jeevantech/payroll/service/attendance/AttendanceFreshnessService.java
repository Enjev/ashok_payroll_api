package com.jeevantech.payroll.service.attendance;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Answers "is this monthly summary still a true copy of the daily records?".
 *
 * <p>A DRAFT summary is stale when any of these holds:</p>
 * <ul>
 *   <li>it is flagged {@code is_stale} (a write was seen by {@link AttendanceChangeTracker});</li>
 *   <li>it has never recorded when it was computed;</li>
 *   <li>a daily record in the month was updated after the summary was computed. This does not rely
 *       on the flag at all, so it still catches an edit that raced with a consolidation, or a write
 *       made by something that bypassed the listener (a SQL script).</li>
 * </ul>
 * FINALIZED rows are not evaluated: nothing is allowed to change under them.
 */
@Service
@RequiredArgsConstructor
public class AttendanceFreshnessService {

    private final JdbcTemplate jdbc;

    private static final String STALE_PREDICATE =
            "(m.is_stale = TRUE OR m.last_consolidated_at IS NULL OR EXISTS ("
          + "   SELECT 1 FROM emp_attend_daily_summary d "
          + "   WHERE d.emp_no = m.emp_no AND d.attend_date BETWEEN ? AND ? "
          + "     AND d.updated_date_time > m.last_consolidated_at))";

    /** Employees whose DRAFT summary for the month is stale. */
    public Set<String> staleEmpNos(int year, int month) {
        YearMonth ym = YearMonth.of(year, month);
        List<String> rows = jdbc.queryForList(
                "SELECT m.emp_no FROM emp_attend_monthly_summary m "
              + "WHERE m.summary_year = ? AND m.summary_month = ? AND m.status = 'DRAFT' AND " + STALE_PREDICATE,
                String.class, year, month, ym.atDay(1), ym.atEndOfMonth());
        return new HashSet<>(rows);
    }

    public boolean isStale(String empNo, int year, int month) {
        YearMonth ym = YearMonth.of(year, month);
        Boolean stale = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM emp_attend_monthly_summary m "
              + "WHERE m.emp_no = ? AND m.summary_year = ? AND m.summary_month = ? AND m.status = 'DRAFT' AND "
              + STALE_PREDICATE + ")",
                Boolean.class, empNo, year, month, ym.atDay(1), ym.atEndOfMonth());
        return Boolean.TRUE.equals(stale);
    }

    /** Count of stale DRAFT summaries in a month — for the page header. */
    public int countStale(int year, int month) {
        return staleEmpNos(year, month).size();
    }

    /** Convenience for tests and callers holding a date. */
    public boolean isStale(String empNo, LocalDate anyDayInMonth) {
        return isStale(empNo, anyDayInMonth.getYear(), anyDayInMonth.getMonthValue());
    }
}
