package com.jeevantech.payroll.service.attendance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.function.Predicate;

/**
 * Pure working-day counting for leave (no database).
 *
 * <p>Decision: only working days are charged. The employee's weekly-off day(s) and the branch's
 * public holidays inside the range are not counted. A half-day portion on the first/last day counts
 * 0.5 only when that day is a working day (a half day on an off day charges nothing).
 */
public final class LeaveDayCounter {

    private static final BigDecimal HALF = new BigDecimal("0.5");

    private LeaveDayCounter() {
    }

    /**
     * @param nonWorkingDay true for a week-off or a public holiday
     * @return number of leave days to charge (may be zero when the whole range is non-working)
     */
    public static BigDecimal count(LocalDate fromDate, LocalDate toDate, String fromDayPortion, String toDayPortion,
                                   Predicate<LocalDate> nonWorkingDay) {
        BigDecimal total = BigDecimal.ZERO;
        for (LocalDate d = fromDate; !d.isAfter(toDate); d = d.plusDays(1)) {
            if (nonWorkingDay.test(d)) continue;
            BigDecimal day = BigDecimal.ONE;
            boolean first = d.equals(fromDate);
            boolean last = d.equals(toDate);
            if (first && last) {
                if (!"FULL".equals(fromDayPortion)) day = HALF;
            } else {
                if (first && !"FULL".equals(fromDayPortion)) day = day.subtract(HALF);
                if (last && !"FULL".equals(toDayPortion)) day = day.subtract(HALF);
            }
            total = total.add(day);
        }
        return total;
    }

    /** True when {@code date}'s weekday appears in a week-off value such as "SUNDAY" or "SATURDAY,SUNDAY". */
    public static boolean isWeekOff(LocalDate date, String weekOffDay) {
        if (weekOffDay == null || weekOffDay.isBlank()) return false;
        String dayName = date.getDayOfWeek().name();
        return Arrays.stream(weekOffDay.split(",")).map(String::trim).anyMatch(d -> d.equalsIgnoreCase(dayName));
    }
}
