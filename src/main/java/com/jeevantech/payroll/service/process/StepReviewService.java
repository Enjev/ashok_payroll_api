package com.jeevantech.payroll.service.process;

import com.jeevantech.payroll.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.*;

/**
 * Read-only "what is in this step for this batch" tables, so the person working through the process
 * can review each step without leaving the page. Reads the same tables the old pages read, filtered to
 * the batch's live members; it stores and calculates nothing, so it cannot disagree with those pages.
 */
@Service
@RequiredArgsConstructor
public class StepReviewService {

    public record Column(String key, String title, boolean money) {}
    public record Review(String stepKey, String summary, List<Column> columns, List<Map<String, Object>> rows,
                         String editPath, List<Map<String, Object>> items) {}

    private static final int CHUNK = 1000;
    /** Active, effective by month end, and either for this month or recurring (no month set). */
    private static final String APPLIES = "UPPER(status) = 'ACTIVE' AND (pay_month = :m OR pay_month IS NULL) "
            + "AND effective_from_date <= :monthEnd";

    private final BatchStore store;
    private final NamedParameterJdbcTemplate jdbc;

    public Review review(long batchId, String stepKey) {
        BatchStore.Batch b = store.findBatch(batchId)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollBatch", "id", batchId));
        List<String> emps = store.liveMemberEmpNos(batchId);
        YearMonth ym = YearMonth.parse(b.payMonth());
        Map<String, String> names = new HashMap<>();
        for (List<String> part : chunks(emps)) {
            jdbc.query("SELECT emp_no, emp_name FROM emp_master WHERE emp_no IN (:e)",
                    new MapSqlParameterSource("e", part), rs -> { names.put(rs.getString(1), rs.getString(2)); });
        }
        // emp_no -> row, kept in employee order so every table lists the same people the same way
        Map<String, Map<String, Object>> rows = new TreeMap<>();
        for (String e : emps) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("empNo", e);
            r.put("empName", names.getOrDefault(e, e));
            rows.put(e, r);
        }
        List<Column> cols = new ArrayList<>();
        String editPath = null;
        List<Map<String, Object>> items = null;

        switch (stepKey) {
            case ProcessSteps.OVERTIME -> {
                editPath = "/overtime/payment";
                cols.add(new Column("hours", "Overtime hours", false));
                cols.add(new Column("amount", "Overtime amount", true));
                cols.add(new Column("status", "Status", false));
                fill(rows, emps, "SELECT emp_no, SUM(overtime_hours) AS hours, SUM(overtime_amount) AS amount, "
                        + "MAX(status) AS status FROM emp_overtime_calculation WHERE emp_no IN (:e) "
                        + "AND calculation_year = :y AND calculation_month = :mo GROUP BY emp_no", ym);
            }
            case ProcessSteps.INCENTIVES -> {
                editPath = "/salary/allowance-deduction";
                cols.add(new Column("incentives", "Incentives", true));
                cols.add(new Column("items", "Items", false));
                fill(rows, emps, "SELECT emp_no, SUM(amount) AS incentives, COUNT(*) AS items FROM emp_allowance_deduction "
                        + "WHERE emp_no IN (:e) AND UPPER(variable_type) = 'INCENTIVE' AND " + APPLIES + " GROUP BY emp_no", ym);
                items = lineItems(emps, "'INCENTIVE'", ym, names);
            }
            case ProcessSteps.ALLOWANCE_DEDUCTION -> {
                editPath = "/salary/allowance-deduction";
                cols.add(new Column("allowances", "Allowances", true));
                cols.add(new Column("deductions", "Deductions", true));
                cols.add(new Column("items", "Items", false));
                fill(rows, emps, "SELECT emp_no, "
                        + "SUM(CASE WHEN UPPER(variable_type) = 'ALLOWANCE' THEN amount ELSE 0 END) AS allowances, "
                        + "SUM(CASE WHEN UPPER(variable_type) = 'DEDUCTION' THEN amount ELSE 0 END) AS deductions, "
                        + "COUNT(*) AS items FROM emp_allowance_deduction WHERE emp_no IN (:e) "
                        + "AND UPPER(variable_type) IN ('ALLOWANCE', 'DEDUCTION') AND " + APPLIES + " GROUP BY emp_no", ym);
                items = lineItems(emps, "'ALLOWANCE', 'DEDUCTION'", ym, names);
            }
            case ProcessSteps.LOANS_EL -> {
                editPath = "/salary/loans";
                cols.add(new Column("emi", "Loan instalment", true));
                cols.add(new Column("elDays", "EL days on payslip", false));
                cols.add(new Column("elAmount", "EL amount on payslip", true));
                fill(rows, emps, "SELECT l.emp_no, SUM(r.emi_amount) AS emi FROM emp_loan_repayment r "
                        + "JOIN emp_loan l ON l.id = r.loan_id WHERE l.emp_no IN (:e) AND r.pay_month = :m "
                        + "GROUP BY l.emp_no", ym);
                fill(rows, emps, "SELECT emp_no, SUM(days) AS elDays, SUM(amount) AS elAmount FROM emp_el_encashment "
                        + "WHERE emp_no IN (:e) AND pay_month = :m AND payment_mode = 'PAYSLIP' AND status = 'PENDING' "
                        + "GROUP BY emp_no", ym);
            }
            case ProcessSteps.PREVIEW -> {
                editPath = "/salary/calculation";
                cols.add(new Column("overtime", "Overtime", true));
                cols.add(new Column("allowances", "Allowances", true));
                cols.add(new Column("deductions", "Deductions", true));
                cols.add(new Column("emi", "Loan instalment", true));
                cols.add(new Column("elAmount", "EL on payslip", true));
                fill(rows, emps, "SELECT emp_no, SUM(overtime_amount) AS overtime FROM emp_overtime_calculation "
                        + "WHERE emp_no IN (:e) AND calculation_year = :y AND calculation_month = :mo GROUP BY emp_no", ym);
                fill(rows, emps, "SELECT emp_no, "
                        + "SUM(CASE WHEN UPPER(variable_type) IN ('ALLOWANCE', 'INCENTIVE') THEN amount ELSE 0 END) AS allowances, "
                        + "SUM(CASE WHEN UPPER(variable_type) = 'DEDUCTION' THEN amount ELSE 0 END) AS deductions "
                        + "FROM emp_allowance_deduction WHERE emp_no IN (:e) AND " + APPLIES + " GROUP BY emp_no", ym);
                fill(rows, emps, "SELECT l.emp_no, SUM(r.emi_amount) AS emi FROM emp_loan_repayment r "
                        + "JOIN emp_loan l ON l.id = r.loan_id WHERE l.emp_no IN (:e) AND r.pay_month = :m "
                        + "GROUP BY l.emp_no", ym);
                fill(rows, emps, "SELECT emp_no, SUM(amount) AS elAmount FROM emp_el_encashment WHERE emp_no IN (:e) "
                        + "AND pay_month = :m AND payment_mode = 'PAYSLIP' AND status = 'PENDING' GROUP BY emp_no", ym);
            }
            default -> throw new IllegalArgumentException("No review is available for this step");
        }

        // Only people who actually have something in this step are listed; the rest would be noise.
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : rows.values()) {
            boolean any = false;
            for (Column c : cols) {
                Object v = r.get(c.key());
                if (v instanceof BigDecimal bd && bd.signum() != 0) any = true;
            }
            if (any) out.add(r);
        }
        String summary = out.size() + " of " + emps.size() + " employee(s) have entries for " + b.payMonth();
        return new Review(stepKey, summary, cols, out, editPath, items);
    }

    /** The individual lines behind an allowance/incentive/deduction step, so each can be removed. */
    private List<Map<String, Object>> lineItems(List<String> emps, String types, YearMonth ym, Map<String, String> names) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (List<String> part : chunks(emps)) {
            MapSqlParameterSource p = new MapSqlParameterSource("e", part).addValue("m", ym.toString())
                    .addValue("monthEnd", java.sql.Date.valueOf(ym.atEndOfMonth()));
            jdbc.query("SELECT assign_id, emp_no, variable_name, variable_type, amount, pay_month "
                    + "FROM emp_allowance_deduction WHERE emp_no IN (:e) AND UPPER(variable_type) IN (" + types + ") AND "
                    + APPLIES + " ORDER BY emp_no, variable_name", p, rs -> {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("assignId", rs.getInt("assign_id"));
                r.put("empNo", rs.getString("emp_no"));
                r.put("empName", names.getOrDefault(rs.getString("emp_no"), rs.getString("emp_no")));
                r.put("name", rs.getString("variable_name"));
                r.put("type", rs.getString("variable_type"));
                r.put("amount", rs.getBigDecimal("amount"));
                // lines with no month set are recurring: removing one here would change other months too
                r.put("recurring", rs.getString("pay_month") == null);
                out.add(r);
            });
        }
        return out;
    }

    /** Runs a query whose first column is emp_no and merges every other column into that employee's row. */
    private void fill(Map<String, Map<String, Object>> rows, List<String> emps, String sql, YearMonth ym) {
        for (List<String> part : chunks(emps)) {
            MapSqlParameterSource p = new MapSqlParameterSource("e", part)
                    .addValue("m", ym.toString()).addValue("monthEnd", java.sql.Date.valueOf(ym.atEndOfMonth())).addValue("y", ym.getYear()).addValue("mo", ym.getMonthValue());
            jdbc.query(sql, p, rs -> {
                Map<String, Object> r = rows.get(rs.getString(1));
                if (r == null) return;
                var md = rs.getMetaData();
                for (int i = 2; i <= md.getColumnCount(); i++) {
                    Object v = rs.getObject(i);
                    // Postgres folds unquoted aliases to lower case, so match them back by lower-casing
                    r.put(alias(md.getColumnLabel(i)), v instanceof Number n && !(v instanceof BigDecimal)
                            ? (Object) new BigDecimal(n.toString()) : v);
                }
            });
        }
    }

    private static String alias(String label) {
        return switch (label.toLowerCase()) {
            case "elamount" -> "elAmount";
            case "eldays" -> "elDays";
            default -> label.toLowerCase();
        };
    }

    private static List<List<String>> chunks(List<String> all) {
        List<List<String>> out = new ArrayList<>();
        for (int i = 0; i < all.size(); i += CHUNK) out.add(all.subList(i, Math.min(i + CHUNK, all.size())));
        return out;
    }
}
