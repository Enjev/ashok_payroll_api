package com.jeevantech.payroll.service.salary;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * Money that is owed but has not been paid out, for each of the four payment tracks.
 *
 * <p>Salary, bonus, EL and settlement are separate tracks in Payment Distribution. An item is "due"
 * when it has been calculated or approved but has no payment recorded in {@code payment_distribution}
 * (the same test Payment Distribution itself uses to list what can still be paid). Nothing here is
 * stored: it is always read from the source tables, so it cannot drift from what Payment
 * Distribution shows.</p>
 *
 * <p><b>Overdue</b> means past the {@code app.payments-due.overdue-day}th (default 10) of the month
 * after the item's month: salary and EL use their pay month; bonus and settlement use the month they
 * were calculated / settled.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentsDueService {

    public enum Track { SALARY, BONUS, EL, SETTLEMENT }

    public record DueItem(String track, String empNo, String empName, String period, BigDecimal amount,
                          LocalDate dueDate, long daysOverdue) {}

    public record TrackSummary(String track, int count, BigDecimal amount, int overdueCount,
                               BigDecimal overdueAmount, long oldestDaysOverdue) {}

    private final JdbcTemplate jdbc;

    @Value("${app.payments-due.overdue-day:10}")
    private int overdueDay = 10;

    private static final Map<Track, String> SQL = new EnumMap<>(Track.class);
    static {
        SQL.put(Track.SALARY,
                "SELECT e.emp_no, m.emp_name, r.pay_month AS period, e.net_pay AS amount "
              + "FROM payroll_run_entry e JOIN payroll_run r ON r.id = e.run_id JOIN emp_master m ON m.emp_no = e.emp_no "
              + "WHERE r.status = 'PUBLISHED' AND r.is_active = TRUE AND COALESCE(e.net_pay, 0) > 0 "
              + "AND NOT EXISTS (SELECT 1 FROM payment_distribution pd WHERE pd.emp_no = e.emp_no "
              + "AND UPPER(pd.earnings_type) = 'SALARY' AND pd.earning_period = r.pay_month)");
        SQL.put(Track.EL,
                "SELECT g.emp_no, m.emp_name, g.pay_month AS period, g.amount AS amount "
              + "FROM emp_el_encashment g JOIN emp_master m ON m.emp_no = g.emp_no "
              + "WHERE g.payment_mode = 'SEPARATE' AND g.status = 'PENDING' AND COALESCE(g.amount, 0) > 0 "
              + "AND NOT EXISTS (SELECT 1 FROM payment_distribution pd WHERE pd.emp_no = g.emp_no "
              + "AND UPPER(pd.earnings_type) = 'EL' AND pd.earning_period = g.pay_month)");
        SQL.put(Track.BONUS,
                "SELECT b.emp_no, m.emp_name, "
              + "TO_CHAR(COALESCE(b.calculation_date, b.created_date_time, NOW()), 'YYYY-MM') AS period, "
              + "CASE WHEN (COALESCE(b.bonus_amount, 0) + COALESCE(b.ex_gratia_amount, 0)) > 0 "
              + "THEN (COALESCE(b.bonus_amount, 0) + COALESCE(b.ex_gratia_amount, 0)) ELSE COALESCE(b.paid_amount, 0) END AS amount "
              + "FROM emp_bonus_calculation b JOIN emp_master m ON m.emp_no = b.emp_no "
              // calculation_date is only set once a bonus has really been calculated. A PENDING row
              // without one is next cycle's preview, not money owed. (A reverted payment goes back to
              // PENDING but keeps its date, so it is still due. Do not filter on status for that reason.)
              + "WHERE b.calculation_date IS NOT NULL "
              + "AND (COALESCE(b.bonus_amount, 0) + COALESCE(b.ex_gratia_amount, 0) > 0 OR COALESCE(b.paid_amount, 0) > 0) "
              + "AND NOT EXISTS (SELECT 1 FROM payment_distribution pd WHERE pd.emp_no = b.emp_no "
              + "AND UPPER(pd.earnings_type) = 'BONUS' AND pd.earning_period = CAST(b.calculation_year AS VARCHAR))");
        SQL.put(Track.SETTLEMENT,
                "SELECT s.emp_no, m.emp_name, TO_CHAR(s.settlement_date, 'YYYY-MM') AS period, "
              + "COALESCE(s.net_settlement_amount, 0) AS amount "
              + "FROM emp_exit_settlement s JOIN emp_master m ON m.emp_no = s.emp_no "
              + "WHERE (s.status IS NULL OR s.status <> 'PAID') AND COALESCE(s.net_settlement_amount, 0) > 0 "
              + "AND NOT EXISTS (SELECT 1 FROM payment_distribution pd WHERE pd.emp_no = s.emp_no "
              + "AND UPPER(pd.earnings_type) = 'SETTLEMENT' "
              + "AND pd.earning_period = COALESCE(TO_CHAR(s.settlement_date, 'YYYY-MM'), 'N/A'))");
    }

    static String sql(Track track) {
        return SQL.get(track);
    }

    /** Overdue after the Nth of the month following {@code period}; no period means no due date. */
    static LocalDate dueDate(String period, int overdueDay) {
        if (period == null || period.length() != 7) return null;
        try {
            return YearMonth.parse(period).plusMonths(1).atDay(Math.min(Math.max(overdueDay, 1), 28));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    static long daysOverdue(LocalDate due, LocalDate today) {
        if (due == null || !today.isAfter(due)) return 0;
        return ChronoUnit.DAYS.between(due, today);
    }

    public List<DueItem> items(Track track, LocalDate today) {
        List<DueItem> out = new ArrayList<>();
        jdbc.query(SQL.get(track) + " ORDER BY 1", rs -> {
            String period = rs.getString("period");
            LocalDate due = dueDate(period, overdueDay);
            out.add(new DueItem(track.name(), rs.getString("emp_no"), rs.getString("emp_name"), period,
                    rs.getBigDecimal("amount"), due, daysOverdue(due, today)));
        });
        return out;
    }

    /** All tracks. A track whose source cannot be read is reported empty rather than hiding the rest. */
    public Map<Track, List<DueItem>> all(LocalDate today) {
        Map<Track, List<DueItem>> out = new EnumMap<>(Track.class);
        for (Track t : Track.values()) {
            try {
                out.put(t, items(t, today));
            } catch (RuntimeException ex) {
                log.error("Payments due: could not read {} ({})", t, ex.toString());
                out.put(t, List.of());
            }
        }
        return out;
    }

    public List<TrackSummary> summary(LocalDate today) {
        List<TrackSummary> out = new ArrayList<>();
        all(today).forEach((track, items) -> {
            BigDecimal total = BigDecimal.ZERO, overdueAmt = BigDecimal.ZERO;
            int overdue = 0;
            long oldest = 0;
            for (DueItem i : items) {
                BigDecimal a = i.amount() == null ? BigDecimal.ZERO : i.amount();
                total = total.add(a);
                if (i.daysOverdue() > 0) {
                    overdue++;
                    overdueAmt = overdueAmt.add(a);
                    oldest = Math.max(oldest, i.daysOverdue());
                }
            }
            out.add(new TrackSummary(track.name(), items.size(), total, overdue, overdueAmt, oldest));
        });
        return out;
    }
}
