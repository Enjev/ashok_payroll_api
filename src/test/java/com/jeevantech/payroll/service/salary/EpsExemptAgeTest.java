package com.jeevantech.payroll.service.salary;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EpsExemptAgeTest {

    private static final YearMonth NOV_2026 = YearMonth.of(2026, 11);

    @Test
    void exemptOnceTheEmployeeHasTurned58ByTheFirstOfTheMonth() {
        assertTrue(SalaryCalculationService.isEpsExempt(LocalDate.of(1968, 1, 15), NOV_2026));
        assertTrue(SalaryCalculationService.isEpsExempt(LocalDate.of(1968, 11, 1), NOV_2026));
    }

    @Test
    void notExemptBeforeThe58thBirthdayOrWithoutABirthDate() {
        assertFalse(SalaryCalculationService.isEpsExempt(LocalDate.of(1968, 11, 2), NOV_2026));
        assertFalse(SalaryCalculationService.isEpsExempt(LocalDate.of(1990, 5, 5), NOV_2026));
        assertFalse(SalaryCalculationService.isEpsExempt(null, NOV_2026));
    }
}
