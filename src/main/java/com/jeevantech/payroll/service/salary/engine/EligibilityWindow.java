package com.jeevantech.payroll.service.salary.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * How many days of an employee's pay period a statutory benefit (PF or ESI) covers.
 *
 * <p>Eligibility used to be a plain yes/no, so an employee who became eligible on the 18th was
 * treated as eligible for the whole month, or not at all. With an optional start and end date the
 * benefit covers only the days inside that window, and the contribution is worked out on the earned
 * base of those days: {@code base x eligibleDays / periodDays}. The ceiling is applied after that,
 * because the statutory ceiling caps the wages of the months the member is covered, it is not itself
 * prorated.</p>
 *
 * <p>Pure, so it can be checked on dates alone.</p>
 */
public final class EligibilityWindow {

    private EligibilityWindow() { }

    /** Days of the period covered by the benefit and the period's total days. */
    public record Share(int eligibleDays, int periodDays) {
        public boolean partial() { return eligibleDays < periodDays; }
        public boolean none()    { return eligibleDays == 0; }
    }

    /**
     * @param periodStart first day of the employee's pay period (already narrowed by joining/exit)
     * @param periodEnd   last day of the pay period
     * @param from        first covered day, or null for no start limit
     * @param to          last covered day, or null for no end limit
     */
    public static Share share(LocalDate periodStart, LocalDate periodEnd, LocalDate from, LocalDate to) {
        int period = (int) ChronoUnit.DAYS.between(periodStart, periodEnd) + 1;
        LocalDate start = from != null && from.isAfter(periodStart) ? from : periodStart;
        LocalDate end = to != null && to.isBefore(periodEnd) ? to : periodEnd;
        int eligible = (int) ChronoUnit.DAYS.between(start, end) + 1;
        return new Share(Math.max(0, Math.min(eligible, period)), period);
    }

    /**
     * {@code base x eligibleDays / periodDays}, multiplying first and dividing once so no rounded
     * fraction leaks into the figure. Unchanged when the whole period is covered or no share is given.
     */
    public static BigDecimal scale(BigDecimal base, Integer eligibleDays, Integer periodDays) {
        if (base == null || eligibleDays == null || periodDays == null || periodDays <= 0
                || eligibleDays >= periodDays) {
            return base;
        }
        return base.multiply(BigDecimal.valueOf(Math.max(0, eligibleDays)))
                .divide(BigDecimal.valueOf(periodDays), RoundingPolicy.INTERMEDIATE_SCALE, RoundingMode.HALF_UP);
    }
}
