package com.jeevantech.payroll.service.salary.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Proration for a <b>weekly</b> contracted salary.
 *
 * <pre>
 *   D = 7 (DAYS_7), 6 (DAYS_6), or 5 (DAYS_5) per CalculationType
 *   P = W + O + H + 2*H_dw + L  (for DAYS_7, week-offs are paid)
 *   P = W +     H + 2*H_dw + L  (for DAYS_6 and DAYS_5, week-offs are unpaid rest days)
 *   f = P / D
 *   earned[k] = (contracted[k] * P) / D
 * </pre>
 *
 * <p>Weekly salaries are specified as weekly rates (e.g. ₹3,500/week).
 * In a standard 7-day week (DAYS_7), the daily equivalent is ₹500/day, and paid days
 * include worked days, week-offs, holidays, and paid leave.
 * In a 6-day week (DAYS_6), the daily equivalent is 3,500 / 6 = ₹583.33/day, and rest days are unpaid.</p>
 */
public class WeeklyProration implements ProrationStrategy {

    @Override
    public SalaryType salaryType() {
        return SalaryType.WEEKLY;
    }

    @Override
    public int denominatorDays(AttendanceDays days, CalculationType calculationType) {
        CalculationType ct = calculationType == null ? CalculationType.DAYS_7 : calculationType;
        return switch (ct) {
            case DAYS_6 -> 6;
            case DAYS_5 -> 5;
            default     -> 7; // DAYS_7 is the standard default for weekly
        };
    }

    @Override
    public BigDecimal factor(AttendanceDays days, CalculationType calculationType, BigDecimal holidayMultiplier) {
        int d = denominatorDays(days, calculationType);
        if (d <= 0) return BigDecimal.ZERO;
        return paidWeight(days, calculationType, holidayMultiplier)
                .divide(BigDecimal.valueOf(d), RoundingPolicy.INTERMEDIATE_SCALE, RoundingMode.HALF_UP);
    }

    @Override
    public List<EarnedComponent> proratedComponents(List<PayComponent> components,
                                                    AttendanceDays days,
                                                    CalculationType calculationType,
                                                    BigDecimal holidayMultiplier) {
        int d = denominatorDays(days, calculationType);
        if (d <= 0) {
            return components.stream()
                    .map(c -> new EarnedComponent(c, BigDecimal.ZERO))
                    .toList();
        }
        BigDecimal p = paidWeight(days, calculationType, holidayMultiplier);
        BigDecimal divisor = BigDecimal.valueOf(d);
        return components.stream()
                .map(c -> new EarnedComponent(c,
                        c.contractedAmount()
                                .multiply(p)
                                .divide(divisor, RoundingPolicy.INTERMEDIATE_SCALE, RoundingMode.HALF_UP)))
                .toList();
    }
}
