package com.jeevantech.payroll.service.employee;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * How a task rating becomes the figures the machine side already reports, so task work reads the
 * same on the dashboards, the promotion analysis and the reports.
 *
 * <ul>
 *   <li><b>Efficiency %</b> is the 0–10 rating times ten, scaled down when the team took longer
 *       than the hours estimated for the task: rating 8 over 6 h against 4 h estimated is
 *       80% x 4/6 = 53.3%. Finishing early does not raise it above what the rating says.</li>
 *   <li><b>Bad / Good / Better</b> read the adjusted efficiency: under 50% is Bad, 50% up to 80%
 *       Good, 80% and over Better (the 5 and 8 out of 10 cut-offs).</li>
 *   <li><b>Low / Equal / High</b> compares the team's size with the persons the chosen tasks need
 *       (the minimums and the maximums of the selected tasks, added up).</li>
 * </ul>
 */
public final class TaskRatings {

    public static final BigDecimal BAD_BELOW = new BigDecimal("50");
    public static final BigDecimal BETTER_FROM = new BigDecimal("80");

    private TaskRatings() {}

    /** Rating alone, 0–10 → %, one decimal; null stays null. */
    public static BigDecimal efficiencyPercent(BigDecimal rating) {
        return efficiencyPercent(rating, null, null);
    }

    /**
     * Rating-based efficiency, reduced by the share of time over the estimate. Without usable hours
     * (missing or not above the estimate) it is the rating alone.
     */
    public static BigDecimal efficiencyPercent(BigDecimal rating, BigDecimal estimatedHours, BigDecimal workedHours) {
        if (rating == null) return null;
        BigDecimal base = rating.multiply(BigDecimal.TEN);
        if (estimatedHours != null && workedHours != null
                && estimatedHours.signum() > 0 && workedHours.compareTo(estimatedHours) > 0) {
            base = base.multiply(estimatedHours).divide(workedHours, 6, RoundingMode.HALF_UP);
        }
        return base.setScale(1, RoundingMode.HALF_UP);
    }

    /** Hours over the estimate; zero when on time, early, or either figure is missing. */
    public static BigDecimal overrunHours(BigDecimal estimatedHours, BigDecimal workedHours) {
        if (estimatedHours == null || workedHours == null || workedHours.compareTo(estimatedHours) <= 0) {
            return BigDecimal.ZERO;
        }
        return workedHours.subtract(estimatedHours).setScale(2, RoundingMode.HALF_UP);
    }

    /** "Bad", "Good" or "Better" from an efficiency %; null when there is none. */
    public static String band(BigDecimal efficiencyPercent) {
        if (efficiencyPercent == null) return null;
        if (efficiencyPercent.compareTo(BAD_BELOW) < 0) return "Bad";
        if (efficiencyPercent.compareTo(BETTER_FROM) < 0) return "Good";
        return "Better";
    }

    /** "Low" under the minimum, "High" over the maximum, otherwise "Equal". */
    public static String headcountBand(int teamSize, int minPersons, int maxPersons) {
        if (teamSize < minPersons) return "Low";
        if (teamSize > maxPersons) return "High";
        return "Equal";
    }
}
