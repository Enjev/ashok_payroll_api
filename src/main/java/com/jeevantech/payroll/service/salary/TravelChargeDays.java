package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.employee.EmpTravelDeductionAssignment;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Bus fee days for one travel period. Payroll and the allowance/deduction preview both use this,
 * so they cannot disagree.
 */
public final class TravelChargeDays {

    private static final BigDecimal HALF = new BigDecimal("0.5");

    private TravelChargeDays() {
    }

    /** True when the travel period spans every day from {@code start} to {@code end}. */
    public static boolean coversWholePeriod(EmpTravelDeductionAssignment a, LocalDate start, LocalDate end) {
        return (a.getEffectiveFrom() == null || !a.getEffectiveFrom().isAfter(start))
                && (a.getEffectiveTo() == null || !a.getEffectiveTo().isBefore(end));
    }

    /**
     * Worked days to charge for this travel period inside {@code start..end}.
     *
     * @param periodWorkedDays present + holiday-worked days for the whole period; used as is when the
     *                         travel period covers it, and as the ceiling when it covers only part
     * @param daily            the employee's daily attendance, needed only for a partial period
     */
    public static BigDecimal chargeable(EmpTravelDeductionAssignment a, LocalDate start, LocalDate end,
                                        BigDecimal periodWorkedDays, List<EmpAttendDailySummary> daily) {
        if (coversWholePeriod(a, start, end)) {
            return periodWorkedDays;
        }
        LocalDate from = a.getEffectiveFrom() != null && a.getEffectiveFrom().isAfter(start)
                ? a.getEffectiveFrom() : start;
        LocalDate to = a.getEffectiveTo() != null && a.getEffectiveTo().isBefore(end)
                ? a.getEffectiveTo() : end;

        BigDecimal days = BigDecimal.ZERO;
        for (EmpAttendDailySummary s : daily) {
            LocalDate d = s.getAttendDate();
            if (d == null || d.isBefore(from) || d.isAfter(to)) continue;
            days = days.add(workedValue(s.getStatus()));
        }
        return days.min(periodWorkedDays);
    }

    /** Same day values as monthly attendance consolidation (present + holiday worked). */
    private static BigDecimal workedValue(String status) {
        if (status == null) return BigDecimal.ZERO;
        return switch (status.toUpperCase()) {
            case "PRESENT", "ON_DUTY", "HOLIDAY_WORKED", "HALF_DAY_PERMISSION" -> BigDecimal.ONE;
            case "HALF_DAY", "HALF_DAY_LEAVE", "HALF_DAY_ON_DUTY" -> HALF;
            default -> BigDecimal.ZERO;
        };
    }
}
