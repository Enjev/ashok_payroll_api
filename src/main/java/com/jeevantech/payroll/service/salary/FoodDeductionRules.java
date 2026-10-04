package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.master.MasterFoodDeduction;

import java.math.BigDecimal;
import java.util.List;

/**
 * The single place that decides which food-deduction rule applies to an employee and for how many
 * days. Payroll ({@link SalaryCalculationService}) and the assignment preview
 * ({@link AllowanceDeductionPreviewService}) both call this, so the preview can no longer show one
 * figure while payroll deducts another.
 *
 * <p>Product decision: one rule only, never a sum. The rule is the best match by accommodation;
 * where a category has several rules the most specific one wins.</p>
 */
public final class FoodDeductionRules {

    private FoodDeductionRules() { }

    /**
     * Best matching rule for an employee's accommodation, or null when none applies.
     *
     * <p>{@code accommodationProvided} on a rule is an accommodation lookup id (Hostel, PG, ...).
     * Older rows use {@code 1} = any hosteller, {@code 0} = day scholar and {@code null} = applies
     * to everyone. Order of preference: a rule naming the employee's exact accommodation, then the
     * legacy 1/0 rules, then a rule for everyone.</p>
     */
    public static MasterFoodDeduction select(List<MasterFoodDeduction> rules, Integer empAccommodationLookupId) {
        if (rules == null || rules.isEmpty()) return null;
        // 1. exact accommodation (lookup id above 1)
        for (MasterFoodDeduction r : rules) {
            Integer a = r.getAccommodationProvided();
            if (a != null && a > 1 && empAccommodationLookupId != null && a.equals(empAccommodationLookupId)) {
                return r;
            }
        }
        // 2. legacy hosteller / day-scholar
        for (MasterFoodDeduction r : rules) {
            Integer a = r.getAccommodationProvided();
            if (a != null && ((a == 0 && empAccommodationLookupId == null)
                    || (a == 1 && empAccommodationLookupId != null))) {
                return r;
            }
        }
        // 3. a rule for everyone
        for (MasterFoodDeduction r : rules) {
            if (r.getAccommodationProvided() == null) return r;
        }
        return null;
    }

    /**
     * Days the rule charges: present (worked, on duty, holiday worked) when "deduct on present" is
     * on, plus absent days when "deduct on absent" is on, never more than the days in the period.
     */
    public static BigDecimal chargeableDays(MasterFoodDeduction rule,
                                            BigDecimal presentDays,
                                            BigDecimal absentDays,
                                            int calendarDaysInPeriod) {
        BigDecimal days = BigDecimal.ZERO;
        if (rule.getDeductOnPresent() != null && rule.getDeductOnPresent() == 1 && presentDays != null) {
            days = days.add(presentDays);
        }
        if (rule.getDeductOnAbsent() != null && rule.getDeductOnAbsent() == 1 && absentDays != null) {
            days = days.add(absentDays);
        }
        return days.min(BigDecimal.valueOf(calendarDaysInPeriod));
    }
}
