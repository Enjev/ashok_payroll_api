package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.service.salary.engine.PayComponent;
import com.jeevantech.payroll.service.salary.engine.RoundingPolicy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Splits a pay period across the salary assignments in force during it.
 *
 * <p>When an increment or promotion takes effect mid-month the employee has two assignments that
 * month: the old one, closed on the day before, and the new one. Product decision: blend them by
 * calendar days. A revision effective on the 16th of a 30-day month pays half the month at the old
 * salary and half at the new one.</p>
 *
 * <p>The blend is of the contracted component amounts. Attendance proration, the PF/ESI bases and
 * their ceilings are then applied once to the blended figures, which is what the statutory wage
 * actually is for that month.</p>
 *
 * <p>Pure: no repositories, so the weights and the blend can be checked on in-memory assignments.</p>
 */
public final class SalaryAssignmentSplit {

    private SalaryAssignmentSplit() { }

    /** A salary assignment and the number of the employee's active days it covers in the period. */
    public record Segment(EmpSalaryAssignment assignment, int days) { }

    /**
     * The assignments (oldest first) that cover at least one day of {@code [periodStart, periodEnd]},
     * each with its day count. An assignment that starts after the period or ended before it is
     * dropped. Weights are shares of the covered days, so a day that no assignment covers is treated
     * as covered by the nearest one rather than paid as zero.
     */
    public static List<Segment> segments(List<EmpSalaryAssignment> assignments,
                                         LocalDate periodStart, LocalDate periodEnd) {
        List<Segment> out = new ArrayList<>();
        for (EmpSalaryAssignment a : assignments) {
            LocalDate from = a.getEffectiveDate() != null && a.getEffectiveDate().isAfter(periodStart)
                    ? a.getEffectiveDate() : periodStart;
            LocalDate to = a.getEffectiveTo() != null && a.getEffectiveTo().isBefore(periodEnd)
                    ? a.getEffectiveTo() : periodEnd;
            int days = (int) ChronoUnit.DAYS.between(from, to) + 1;
            if (days > 0) out.add(new Segment(a, days));
        }
        return out;
    }

    /**
     * Blend the components of the segments by the share of days each covers. Components are matched by
     * variable, so a component that exists only in the newer assignment (for example a new allowance)
     * is paid for its share of the month only.
     *
     * @param componentsOf how to read an assignment's earning components
     */
    public static List<PayComponent> blend(List<Segment> segments,
                                           Function<EmpSalaryAssignment, List<PayComponent>> componentsOf) {
        int totalDays = segments.stream().mapToInt(Segment::days).sum();
        Map<Integer, BigDecimal> amountByVar = new LinkedHashMap<>();
        Map<Integer, PayComponent> template = new LinkedHashMap<>();
        // Multiply by days first and divide once at the end, so no rounded weight (such as 0.333333)
        // leaks a fraction of a paisa into the blended amount.
        for (Segment sg : segments) {
            BigDecimal days = BigDecimal.valueOf(sg.days());
            for (PayComponent c : componentsOf.apply(sg.assignment())) {
                amountByVar.merge(c.variableId(), c.contractedAmount().multiply(days), BigDecimal::add);
                template.put(c.variableId(), c);   // the later assignment's name and flags win
            }
        }
        BigDecimal divisor = BigDecimal.valueOf(totalDays);
        List<PayComponent> out = new ArrayList<>();
        amountByVar.forEach((id, dayWeighted) -> {
            PayComponent t = template.get(id);
            out.add(new PayComponent(id, t.name(),
                    dayWeighted.divide(divisor, RoundingPolicy.INTERMEDIATE_SCALE, RoundingMode.HALF_UP),
                    t.pfApplicable(), t.esiApplicable()));
        });
        return out;
    }

    /** One line for the payslip notes, for example "50% of the month at the previous salary; 50% ... (from 2026-09-16).". */
    public static String note(List<Segment> segments) {
        int totalDays = segments.stream().mapToInt(Segment::days).sum();
        StringBuilder sb = new StringBuilder("Salary revised during the month: ");
        for (int i = 0; i < segments.size(); i++) {
            Segment sg = segments.get(i);
            if (i > 0) sb.append("; ");
            BigDecimal pct = BigDecimal.valueOf(sg.days() * 100.0 / totalDays).setScale(1, RoundingMode.HALF_UP);
            sb.append(pct.stripTrailingZeros().toPlainString()).append("% of the month at the ")
              .append(i == 0 ? "previous" : "revised").append(" salary");
            if (i > 0) sb.append(" (from ").append(sg.assignment().getEffectiveDate()).append(')');
        }
        return sb.append('.').toString();
    }
}
