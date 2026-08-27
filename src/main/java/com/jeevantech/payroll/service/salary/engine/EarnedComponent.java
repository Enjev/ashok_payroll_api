package com.jeevantech.payroll.service.salary.engine;

import java.math.BigDecimal;

/**
 * A {@link PayComponent} after proration — what the employee actually earned of it this period.
 *
 * <p>{@code earnedAmount} is held at full precision (six decimal places), because rounding here and
 * then summing would drift: the golden STAFF example has BASIC at 6548.387096… and DA at
 * 5612.903225…, and their sum must reproduce 18,709.677419… exactly. Rounding happens only at the
 * display/persistence boundary via {@link #earnedForDisplay()}.</p>
 *
 * @param component    the contracted definition, including its pf/esi flags
 * @param earnedAmount prorated amount at full precision — {@code contracted * f} (MONTHLY)
 *                     or {@code contracted * P} (DAILY)
 */
public record EarnedComponent(PayComponent component, BigDecimal earnedAmount) {

    public String name() { return component.name(); }

    public boolean pfApplicable() { return component.pfApplicable(); }

    public boolean esiApplicable() { return component.esiApplicable(); }

    /** Two-decimal amount for the payslip line and for persistence. */
    public BigDecimal earnedForDisplay() {
        return RoundingPolicy.money(earnedAmount);
    }
}
