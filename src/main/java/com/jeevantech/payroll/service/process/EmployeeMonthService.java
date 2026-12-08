package com.jeevantech.payroll.service.process;

import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything about one employee for one pay month, on one screen: attendance, overtime, allowances
 * and deductions, EL, the payroll run and payslip, bonus, and what has been paid.
 *
 * <p>Read only. Each section is read straight from the table that owns it, so nothing here can
 * disagree with the page that edits it. A section with nothing in it comes back empty, and the screen
 * says so, which is itself useful: it shows what has not been done yet for the month.</p>
 *
 * <p>A run that was discarded, reverted or failed is not shown as the employee's run: it has no
 * effect on pay.</p>
 */
@Service
@RequiredArgsConstructor
public class EmployeeMonthService {

    private static final String LIVE_RUN = "r.status NOT IN ('REVERTED', 'FAILED', 'DISCARDED')";

    private final NamedParameterJdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Map<String, Object> view(String empNo, String payMonth) {
        YearMonth ym;
        try {
            ym = YearMonth.parse(payMonth);
        } catch (RuntimeException ex) {
            throw new ValidationException("Pay month must look like 2026-10.");
        }
        MapSqlParameterSource p = new MapSqlParameterSource("e", empNo).addValue("m", payMonth)
                .addValue("y", ym.getYear()).addValue("mo", ym.getMonthValue());

        List<Map<String, Object>> who = jdbc.queryForList(
                "SELECT e.emp_no AS \"empNo\", e.emp_name AS \"empName\", e.status AS \"status\", "
              + "sc.category_name AS \"salaryCategory\" FROM emp_master e "
              + "LEFT JOIN emp_job_detail jd ON jd.emp_no = e.emp_no "
              + "LEFT JOIN master_salary_category sc ON sc.id = jd.salary_category_fk WHERE e.emp_no = :e", p);
        if (who.isEmpty()) throw new ResourceNotFoundException("Employee", "empNo", empNo);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("employee", who.get(0));
        out.put("payMonth", payMonth);

        out.put("attendance", first(
                "SELECT status AS \"status\", is_stale AS \"stale\", total_working_days AS \"workingDays\", "
              + "present_days AS \"presentDays\", absent_days AS \"absentDays\", leave_days AS \"leaveDays\", "
              + "lop_days AS \"lopDays\", holiday_worked_days AS \"holidayWorkedDays\", week_off_days AS \"weekOffDays\", "
              + "finalized_by AS \"finalizedBy\", finalized_at AS \"finalizedAt\" "
              + "FROM emp_attend_monthly_summary WHERE emp_no = :e AND summary_year = :y AND summary_month = :mo", p));

        out.put("overtimeRequests", jdbc.queryForList(
                "SELECT overtime_id AS \"id\", TO_CHAR(overtime_date, 'YYYY-MM-DD') AS \"date\", ot_minutes AS \"minutes\", status AS \"status\" "
              + "FROM emp_overtime WHERE emp_no = :e AND overtime_date >= :from AND overtime_date <= :to ORDER BY overtime_date",
                p.addValue("from", java.sql.Date.valueOf(ym.atDay(1))).addValue("to", java.sql.Date.valueOf(ym.atEndOfMonth()))));

        out.put("overtimePay", first(
                "SELECT status AS \"status\", is_saved AS \"saved\", overtime_hours AS \"hours\", "
              + "overtime_amount AS \"amount\", paid_amount AS \"paidAmount\" FROM emp_overtime_calculation "
              + "WHERE emp_no = :e AND calculation_year = :y AND calculation_month = :mo AND is_removed = FALSE", p));

        out.put("allowancesDeductions", jdbc.queryForList(
                "SELECT variable_name AS \"name\", variable_type AS \"type\", amount AS \"amount\", status AS \"status\" "
              + "FROM emp_allowance_deduction WHERE emp_no = :e AND pay_month = :m ORDER BY variable_type, variable_name", p));

        out.put("elGrant", first(
                "SELECT days AS \"days\", amount AS \"amount\", status AS \"status\", payment_mode AS \"paymentMode\" "
              + "FROM emp_el_encashment WHERE emp_no = :e AND pay_month = :m AND status <> 'CANCELLED'", p));

        Map<String, Object> run = first(
                "SELECT r.id AS \"runId\", r.status AS \"runStatus\", en.id AS \"entryId\", en.working_days AS \"workingDays\", "
              + "en.paid_days AS \"paidDays\", en.lop_days AS \"lopDays\", en.gross_earnings AS \"gross\", "
              + "en.total_deductions AS \"deductions\", en.net_pay AS \"netPay\" "
              + "FROM payroll_run_entry en JOIN payroll_run r ON r.id = en.run_id "
              + "WHERE en.emp_no = :e AND r.pay_month = :m AND " + LIVE_RUN + " ORDER BY r.id DESC LIMIT 1", p);
        if (run != null) {
            run.put("lines", jdbc.queryForList(
                    "SELECT variable_name AS \"name\", line_type AS \"type\", amount AS \"amount\" "
                  + "FROM payroll_run_entry_line WHERE entry_id = :id ORDER BY line_type DESC, id",
                    new MapSqlParameterSource("id", run.get("entryId"))));
        }
        out.put("payrollRun", run);

        out.put("payslip", first(
                "SELECT id AS \"id\", status AS \"status\", net_pay AS \"netPay\", published_at AS \"publishedAt\" "
              + "FROM emp_payslip WHERE emp_no = :e AND pay_month = :m AND COALESCE(is_active, TRUE) ORDER BY id DESC LIMIT 1", p));

        out.put("bonus", first(
                "SELECT calculation_year AS \"year\", bonus_amount AS \"bonusAmount\", ex_gratia_amount AS \"exGratiaAmount\", "
              + "status AS \"status\", is_paid AS \"markedPaid\" FROM emp_bonus_calculation "
              + "WHERE emp_no = :e AND calculation_year = :y", p));

        out.put("payments", jdbc.queryForList(
                "SELECT earnings_type AS \"type\", earning_period AS \"period\", paid_amount AS \"amount\", "
              + "TO_CHAR(paid_date, 'YYYY-MM-DD') AS \"paidDate\", status AS \"status\" FROM payment_distribution "
              + "WHERE emp_no = :e AND (earning_period = :m OR (UPPER(earnings_type) = 'BONUS' AND earning_period = CAST(:y AS VARCHAR))) "
              + "ORDER BY paid_date, id", p));
        return out;
    }

    private Map<String, Object> first(String sql, MapSqlParameterSource p) {
        List<Map<String, Object>> rows = jdbc.queryForList(sql, p);
        return rows.isEmpty() ? null : new LinkedHashMap<>(rows.get(0));
    }
}
