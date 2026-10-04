package com.jeevantech.payroll.service.salary.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("PF and ESI when the norms change in the middle of a month")
class StatutorySplitTest {

    private static BenefitNormsSnapshot pf(String ceiling, LocalDate from) {
        return new BenefitNormsSnapshot("PF", BigDecimal.ZERO, new BigDecimal(ceiling), new BigDecimal("12"),
                new BigDecimal("3.67"), new BigDecimal("8.33"), new BigDecimal("0.5"), new BigDecimal("0.5"),
                BigDecimal.ZERO, from);
    }

    private static BenefitNormsSnapshot esi(String ceiling, LocalDate from) {
        return new BenefitNormsSnapshot("ESI", new BigDecimal("2600"), new BigDecimal(ceiling), new BigDecimal("0.75"),
                new BigDecimal("3.25"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, from);
    }

    private static final BigDecimal HALF = new BigDecimal("0.5");

    @Test
    @DisplayName("PF: base 11,960, ceiling 15,000 -> 10,000 from the 16th = 1,318 (the live check figures)")
    void pfSplitMatchesHandCalculation() {
        var out = StatutoryCalculator.pf(new BigDecimal("11960"),
                pf("15000", LocalDate.of(2025, 8, 29)), pf("10000", LocalDate.of(2026, 9, 16)), HALF, true);

        assertTrue(out.isSplit());
        assertEquals(0, new BigDecimal("10980").compareTo(out.getBase()), "(11960 + 10000) / 2");
        assertEquals(0, new BigDecimal("1318").compareTo(out.getEmployeePf()), "(1435.20 + 1200) / 2 = 1317.60 -> 1318");
        assertEquals(0, new BigDecimal("915").compareTo(out.getEmployerPf().getEps()));
        assertEquals(0, new BigDecimal("403").compareTo(out.getEmployerPf().getEpf()), "EPF is the residual 1318 - 915");
        assertEquals(out.getEmployerPf().getTotal12(), out.getEmployerPf().getEps().add(out.getEmployerPf().getEpf()));
        assertTrue(out.isCapApplied());
    }

    @Test
    @DisplayName("PF: with no change in the month the result is exactly the old single-norms result")
    void pfNoChangeIsUnchanged() {
        var norms = pf("15000", LocalDate.of(2025, 8, 29));
        var out = StatutoryCalculator.pf(new BigDecimal("11960"), norms, null, BigDecimal.ZERO, true);
        assertFalse(out.isSplit());
        assertEquals(0, new BigDecimal("1435").compareTo(out.getEmployeePf()));
        assertEquals(StatutoryCalculator.employeePf(new BigDecimal("11960"), norms, true), out.getEmployeePf());
    }

    @Test
    @DisplayName("PF: a base below both ceilings is not affected by a ceiling-only change")
    void pfBelowBothCeilings() {
        var out = StatutoryCalculator.pf(new BigDecimal("8417.5"),
                pf("15000", LocalDate.of(2025, 8, 29)), pf("10000", LocalDate.of(2026, 9, 16)), HALF, true);
        assertEquals(0, new BigDecimal("1010").compareTo(out.getEmployeePf()), "same as unsplit: 8417.5 x 12% = 1010.1");
        assertFalse(out.isCapApplied());
    }

    @Test
    @DisplayName("PF: a rate change blends the rates by days")
    void pfRateChange() {
        var newRate = new BenefitNormsSnapshot("PF", BigDecimal.ZERO, new BigDecimal("15000"), new BigDecimal("10"),
                new BigDecimal("3.67"), new BigDecimal("8.33"), new BigDecimal("0.5"), new BigDecimal("0.5"),
                BigDecimal.ZERO, LocalDate.of(2026, 9, 16));
        var out = StatutoryCalculator.pf(new BigDecimal("10000"),
                pf("15000", LocalDate.of(2025, 8, 29)), newRate, HALF, true);
        assertEquals(0, new BigDecimal("1100").compareTo(out.getEmployeePf()), "(12% + 10%) / 2 of 10,000");
    }

    @Test
    @DisplayName("PF: an employee who is not PF-eligible pays nothing in a split month")
    void pfNotEligible() {
        var out = StatutoryCalculator.pf(new BigDecimal("11960"),
                pf("15000", LocalDate.of(2025, 8, 29)), pf("10000", LocalDate.of(2026, 9, 16)), HALF, false);
        assertEquals(0, BigDecimal.ZERO.compareTo(out.getEmployeePf()));
        assertEquals(0, BigDecimal.ZERO.compareTo(out.getEmployerPf().getTotalCost()));
    }

    @Test
    @DisplayName("ESI: base 17,480, ceiling 21,000 -> 15,000 from the 16th rounds the blended amount up once")
    void esiSplit() {
        var out = StatutoryCalculator.esi(new BigDecimal("17480"),
                esi("21000", LocalDate.of(2025, 8, 29)), esi("15000", LocalDate.of(2026, 9, 16)), HALF, true);
        assertTrue(out.isSplit());
        // employee: (131.10 + 112.50) / 2 = 121.80 -> rounded up 122
        assertEquals(0, new BigDecimal("122").compareTo(out.getEmployeeEsi()));
        // employer: (568.10 + 487.50) / 2 = 527.80 -> rounded up 528
        assertEquals(0, new BigDecimal("528").compareTo(out.getEmployerEsi()));
    }

    @Test
    @DisplayName("ESI: with no change in the month it is exactly the old result (132 on 17,480)")
    void esiNoChange() {
        var out = StatutoryCalculator.esi(new BigDecimal("17480"),
                esi("21000", LocalDate.of(2025, 8, 29)), null, BigDecimal.ZERO, true);
        assertFalse(out.isSplit());
        assertEquals(0, new BigDecimal("132").compareTo(out.getEmployeeEsi()));
    }

    @Test
    @DisplayName("ESI: the half of the month whose norms put the base below the minimum pays nothing for that half")
    void esiMinimumPerSide() {
        // base 2,000 is under the 2,600 minimum in both -> nothing due either side
        var out = StatutoryCalculator.esi(new BigDecimal("2000"),
                esi("21000", LocalDate.of(2025, 8, 29)), esi("15000", LocalDate.of(2026, 9, 16)), HALF, true);
        assertEquals(0, BigDecimal.ZERO.compareTo(out.getEmployeeEsi()));
    }
}
