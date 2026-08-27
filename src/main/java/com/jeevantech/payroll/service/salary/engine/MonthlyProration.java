package com.jeevantech.payroll.service.salary.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Proration for a <b>monthly</b> contracted salary.
 *
 * <pre>
 *   D = calendar days in the period (or a fixed 30 / 26, per CalculationType)
 *   P = W + O + H + 2*H_dw + L          week-offs ARE paid for monthly staff
 *   f = P / D
 *   earned[k] = contracted[k] * f
 * </pre>
 *
 * <p>Worked example — the golden STAFF case:</p>
 * <pre>
 *   worked 25, week-off 4, absent 2, 31-day month
 *   D = 31,  P = 25 + 4 = 29,  f = 29/31 = 0.935484
 *   BASIC 7000 * f = 6548.387096…     DA 6000 * f = 5612.903225…
 *   gross = 20000 * f = 18,709.677419…
 * </pre>
 *
 * <p>Worked example — holiday double wages pushing the factor above 1.0:</p>
 * <pre>
 *   worked 23, week-off 5, holiday 1, holiday-WORKED 1, paid leave 1  (31 days, absent 0)
 *   P = 23 + 5 + 1 + (2*1) + 1 = 32
 *   D = 31  (the worked holiday counts ONCE in D — the 2x lives only in P)
 *   f = 32/31 = 1.032258   ->  gross 20,645.16 on a 20,000 salary
 * </pre>
 * <p>That is the intended behaviour. A validation that capped f at 1.0 would quietly remove the
 * premium the business explicitly asked for.</p>
 */
public class MonthlyProration implements ProrationStrategy {

    @Override
    public SalaryType salaryType() {
        return SalaryType.MONTHLY;
    }

    @Override
    public int denominatorDays(AttendanceDays days, CalculationType calculationType) {
        CalculationType ct = calculationType == null ? CalculationType.ACTUAL_MONTH_DAYS : calculationType;
        return ct.denominator(days.calendarDaysInPeriod());
    }

    /**
     * {@code f = P / D}, rounded to {@link RoundingPolicy#INTERMEDIATE_SCALE} places.
     *
     * <p>This value is for <b>reporting</b> — it is what appears on the payslip's "show the working"
     * view. It is deliberately <em>not</em> what {@link #proratedComponents} multiplies by; see the
     * note there on why multiplying by a pre-rounded ratio loses precision.</p>
     */
    @Override
    public BigDecimal factor(AttendanceDays days, CalculationType calculationType) {
        int d = denominatorDays(days, calculationType);
        if (d <= 0) {
            // No denominator means no period — an employee whose active window is empty
            // (joined after the month ended, or left before it began) earns nothing.
            return BigDecimal.ZERO;
        }
        return days.paidWeight(SalaryType.MONTHLY)
                .divide(BigDecimal.valueOf(d), RoundingPolicy.INTERMEDIATE_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * Prorate each component as {@code (contracted * P) / D} — <b>multiply first, divide last</b>.
     *
     * <h2>Why this is not simply {@code contracted * factor()}</h2>
     * <p>Because {@code factor()} is a rounded ratio, and multiplying a large number by a rounded
     * ratio pushes the rounding error upward into rupees. Concretely, on the golden STAFF example
     * with {@code P = 29} and {@code D = 31}:</p>
     * <pre>
     *   contracted * factor      7000 * 0.935484            = 6548.388000    (factor pre-rounded)
     *   (contracted * P) / D     (7000 * 29) / 31           = 6548.387097    (exact to 6 places)
     *   Excel's own formula      =7000/31*(25+4)            = 6548.38709677
     * </pre>
     * <p>Summed across the five components the difference reaches the second decimal place: the ESI
     * base comes out as 19,424.20 by the first route and 19,424.19 by the second, and 19,424.19 is
     * the correct answer. It happens not to change any contribution after rounding on this example,
     * but a base that is wrong in the paise will eventually cross a rounding boundary and move a
     * statutory figure by a rupee — so the accurate route is the only safe one.</p>
     *
     * <p>This mirrors what the business team's spreadsheet does: it divides the component by the
     * month days and multiplies by the paid days, at full spreadsheet precision, never via an
     * intermediate rounded factor.</p>
     */
    @Override
    public java.util.List<EarnedComponent> proratedComponents(java.util.List<PayComponent> components,
                                                             AttendanceDays days,
                                                             CalculationType calculationType) {
        int d = denominatorDays(days, calculationType);
        if (d <= 0) {
            return components.stream()
                    .map(c -> new EarnedComponent(c, BigDecimal.ZERO))
                    .toList();
        }
        BigDecimal paidWeight = days.paidWeight(SalaryType.MONTHLY);
        BigDecimal divisor    = BigDecimal.valueOf(d);
        return components.stream()
                .map(c -> new EarnedComponent(c,
                        c.contractedAmount()
                                .multiply(paidWeight)                       // multiply FIRST
                                .divide(divisor,                            // divide LAST
                                        RoundingPolicy.INTERMEDIATE_SCALE,
                                        RoundingMode.HALF_UP)))
                .toList();
    }
}
