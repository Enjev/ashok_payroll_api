package com.jeevantech.payroll.service.salary.engine;

/**
 * How the proration <em>denominator</em> {@code D} is chosen for a MONTHLY employee — i.e.
 * "how many days do we divide the monthly salary by?"
 *
 * <p>This is configured per salary category in {@code master_salary_calculation_settings} and it
 * changes every payslip, which is why it must never be hardcoded. The business uses
 * {@link #ACTUAL_MONTH_DAYS}.</p>
 *
 * <p><b>Each calendar day counts once in D</b>, including a holiday that was worked. The 2x
 * double-wage premium lives only in the numerator; putting it in both would cancel it out.</p>
 */
public enum CalculationType {

    /**
     * D = the number of calendar days in the employee's active window, capped at 31.
     * August gives 31, February 28 or 29. <b>This is what the business uses.</b>
     */
    ACTUAL_MONTH_DAYS,

    /** D = 30 always, regardless of the real month length. */
    FIXED_30_DAYS,

    /** D = 26 always — the statutory-minimum-wage convention. */
    FIXED_26_DAYS,

    /** D = 7 — standard 7-day week (rest day paid). */
    DAYS_7,

    /** D = 6 — 6-day week (1 rest day unpaid). */
    DAYS_6,

    /** D = 5 — 5-day week (2 rest days unpaid). */
    DAYS_5;

    public static CalculationType fromLabel(String label) {
        if (label == null) return ACTUAL_MONTH_DAYS;
        return switch (label.trim().toUpperCase()) {
            case "FIXED_30_DAYS" -> FIXED_30_DAYS;
            case "FIXED_26_DAYS" -> FIXED_26_DAYS;
            case "7_DAYS", "DAYS_7" -> DAYS_7;
            case "6_DAYS", "DAYS_6" -> DAYS_6;
            case "5_DAYS", "DAYS_5" -> DAYS_5;
            default              -> ACTUAL_MONTH_DAYS;
        };
    }

    /** Resolve D. {@code calendarDaysInPeriod} is only consulted by {@link #ACTUAL_MONTH_DAYS}. */
    public int denominator(int calendarDaysInPeriod) {
        return switch (this) {
            case ACTUAL_MONTH_DAYS -> Math.min(calendarDaysInPeriod, 31);
            case FIXED_30_DAYS     -> 30;
            case FIXED_26_DAYS     -> 26;
            case DAYS_7            -> 7;
            case DAYS_6            -> 6;
            case DAYS_5            -> 5;
        };
    }
}
