package com.jeevantech.payroll.service.process;

import com.jeevantech.payroll.exception.ValidationException;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * What stands in the way of reverting a finalized attendance summary.
 *
 * <p>Once a month's attendance is finalized, pay items are built on it (overtime pay, allowances and
 * deductions for the month, EL grants). Reverting the attendance underneath them would leave them
 * calculated from numbers that no longer exist, so they have to be removed first. The refusal lists
 * exactly what, so HR is told what to clear rather than just "no".</p>
 *
 * <p>A payroll run is checked separately, by the existing payroll-lock guard in the consolidation
 * service. Applies only to months the guided process governs.</p>
 */
@Component
@RequiredArgsConstructor
public class AttendanceRevertGuard {

    private final NamedParameterJdbcTemplate jdbc;
    private final PayrollProcessPolicy policy;

    public record Dependency(String what, int count, String whereToClear) {}

    public List<Dependency> dependencies(String empNo, int year, int month) {
        List<Dependency> out = new ArrayList<>();
        String payMonth = String.format("%04d-%02d", year, month);
        MapSqlParameterSource p = new MapSqlParameterSource("e", empNo).addValue("y", year)
                .addValue("mo", month).addValue("m", payMonth);

        add(out, "Overtime pay calculated", "/overtime/payment",
                "SELECT COUNT(*) FROM emp_overtime_calculation WHERE emp_no = :e AND calculation_year = :y AND calculation_month = :mo AND is_removed = FALSE", p);
        add(out, "Allowance / deduction lines for this month", "/salary/allowance-deduction",
                "SELECT COUNT(*) FROM emp_allowance_deduction WHERE emp_no = :e AND pay_month = :m", p);
        add(out, "EL grant for this month", "/attendance/earned-leave",
                "SELECT COUNT(*) FROM emp_el_encashment WHERE emp_no = :e AND pay_month = :m AND status <> 'CANCELLED'", p);
        return out;
    }

    private void add(List<Dependency> out, String what, String where, String sql, MapSqlParameterSource p) {
        try {
            Integer n = jdbc.queryForObject(sql, p, Integer.class);
            if (n != null && n > 0) out.add(new Dependency(what, n, where));
        } catch (RuntimeException ex) {
            // An unreadable table must not read as "nothing depends on this": refuse instead.
            out.add(new Dependency(what + " (could not be checked)", 1, where));
        }
    }

    /** @throws ValidationException listing everything that has to be cleared first */
    public void assertCanRevert(String empNo, int year, int month) {
        if (!policy.isEnforced(year, month)) return;
        List<Dependency> deps = dependencies(empNo, year, month);
        if (deps.isEmpty()) return;
        StringBuilder sb = new StringBuilder("Cannot revert attendance for ").append(String.format("%04d-%02d", year, month))
                .append(" for employee [").append(empNo).append("]: payroll items were built on it. Remove these first: ");
        for (int i = 0; i < deps.size(); i++) {
            Dependency d = deps.get(i);
            if (i > 0) sb.append("; ");
            sb.append(d.what()).append(" (").append(d.count()).append(") — ").append(d.whereToClear());
        }
        throw new ValidationException(sb.toString());
    }
}
