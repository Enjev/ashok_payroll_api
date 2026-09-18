package com.jeevantech.payroll.service.salary.engine;

import java.math.BigDecimal;
import java.util.List;

/**
 * STEPS 2, 4 and 5 — how a contracted salary becomes an earned salary.
 *
 * <p>There is one implementation per {@link SalaryType}, because MONTHLY and DAILY are genuinely
 * different formulas rather than one formula with different inputs:</p>
 *
 * <pre>
 *   MONTHLY   f = P / D          earned[k] = contracted[k] * f
 *   DAILY     f = P              earned[k] = contracted[k] * P
 * </pre>
 *
 * <p>The multiplication is identical in both cases — {@code contracted * factor()} — which is why
 * {@link #proratedComponents} lives here once. What differs is what {@code factor()} means: a ratio
 * for MONTHLY, a day count for DAILY.</p>
 *
 * <p>Adding WEEKLY later means adding an implementation here, not branching inside the formula.</p>
 */
public interface ProrationStrategy {

    /** Which salary type this strategy handles. */
    SalaryType salaryType();

    /**
     * The denominator D. Zero for DAILY, which has no denominator — its factor is a day count and
     * dividing would be meaningless.
     */
    int denominatorDays(AttendanceDays days, CalculationType calculationType);

    /**
     * The multiplier applied to every contracted component, at full precision.
     *
     * <p><b>May exceed 1.0</b> for MONTHLY when holiday-work premiums outweigh unpaid days. That is
     * correct and intended — clamping it to 1.0 would silently destroy the double-wage
     * entitlement.</p>
     */
    BigDecimal factor(AttendanceDays days, CalculationType calculationType, BigDecimal holidayMultiplier);

    /**
     * Prorate each component individually at full precision.
     *
     * <p><b>Do not</b> prorate the total and split it afterwards. Prorate the parts and let the
     * total emerge: the golden STAFF example needs BASIC at 6548.387096… and DA at 5612.903225…
     * summing to exactly 18,709.677419…, and a rounded-then-summed version drifts.</p>
     */
    default List<EarnedComponent> proratedComponents(List<PayComponent> components, AttendanceDays days, CalculationType calculationType, BigDecimal holidayMultiplier) {
        BigDecimal f = factor(days, calculationType, holidayMultiplier);
        return components.stream()
                .map(c -> new EarnedComponent(c, c.contractedAmount().multiply(f)))
                .toList();
    }

    /**
     * The paid-day weight P for this strategy.
     */
    default BigDecimal paidWeight(AttendanceDays days, CalculationType calculationType, BigDecimal holidayMultiplier) {
        return days.paidWeight(salaryType(), calculationType, holidayMultiplier);
    }

    /** Pick the strategy for a salary type. */
    static ProrationStrategy forType(SalaryType salaryType) {
        return switch (salaryType) {
            case MONTHLY -> new MonthlyProration();
            case DAILY   -> new DailyRateProration();
            case WEEKLY  -> new WeeklyProration();
        };
    }
}

