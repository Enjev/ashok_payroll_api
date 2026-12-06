package com.jeevantech.payroll.service.salary.engine;

import com.jeevantech.payroll.entity.master.AboveCeilingBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("PF and ESI tier rules (below minimum / within / above ceiling) come from the master")
class StatutoryTierRulesTest {

    private static final LocalDate FROM = LocalDate.of(2025, 8, 29);

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    /** PF reference row with explicit tier fields. */
    private static BenefitNormsSnapshot pf(String employerWithin, String eps, String aboveEmployee,
                                           String aboveEmployer, AboveCeilingBase base) {
        return new BenefitNormsSnapshot("PF", bd("0"), bd("15000"), bd("12"), bd(employerWithin), bd(eps),
                bd("0.5"), bd("0.5"), bd("0"), FROM, bd("0"), bd("12"), bd(aboveEmployee), bd(aboveEmployer), base);
    }

    private static BenefitNormsSnapshot esi(String aboveEmployee, String aboveEmployer, AboveCeilingBase base,
                                            String belowEmployee, String belowEmployer) {
        return new BenefitNormsSnapshot("ESI", bd("2600"), bd("21000"), bd("0.75"), bd("3.25"), bd("0"),
                bd("0"), bd("0"), bd("0"), FROM, bd(belowEmployee), bd(belowEmployer),
                bd(aboveEmployee), bd(aboveEmployer), base);
    }

    @Test
    @DisplayName("PF above the ceiling on the ceiling amount = today's flat cap")
    void pfAboveCeilingOnCeiling() {
        var out = StatutoryCalculator.pf(bd("20000"), pf("3.67", "8.33", "12", "12", AboveCeilingBase.CEILING),
                null, null, true);
        assertEquals(0, bd("15000").compareTo(out.getBase()));
        assertTrue(out.isCapApplied());
        assertEquals(0, bd("1800").compareTo(out.getEmployeePf()));
        assertEquals(0, bd("1800").compareTo(out.getEmployerPf().getTotal12()));
        assertEquals(0, bd("550").compareTo(out.getEmployerPf().getEpf()));
    }

    @Test
    @DisplayName("Member aged 58 or over: EPS is 0 and the whole employer 12% is EPF")
    void pfEpsExemptMember() {
        var norms = pf("3.67", "8.33", "12", "12", AboveCeilingBase.CEILING);
        var normal = StatutoryCalculator.pf(bd("7020"), norms, null, null, true);
        var exempt = StatutoryCalculator.pf(bd("7020"), norms, null, null, true, true);

        assertEquals(0, bd("585").compareTo(normal.getEmployerPf().getEps()));
        assertEquals(0, bd("257").compareTo(normal.getEmployerPf().getEpf()));

        assertEquals(0, bd("0").compareTo(exempt.getEmployerPf().getEps()));
        assertEquals(0, bd("842").compareTo(exempt.getEmployerPf().getEpf()));
        // Nothing else moves.
        assertEquals(0, normal.getEmployeePf().compareTo(exempt.getEmployeePf()));
        assertEquals(0, normal.getEmployerPf().getTotal12().compareTo(exempt.getEmployerPf().getTotal12()));
        assertEquals(0, normal.getEmployerPf().getTotalCost().compareTo(exempt.getEmployerPf().getTotalCost()));
    }

    @Test
    @DisplayName("PF above the ceiling on the actual wage, employee 12 and employer 10")
    void pfAboveCeilingOnActualWage() {
        var out = StatutoryCalculator.pf(bd("20000"), pf("3.67", "8.33", "12", "10", AboveCeilingBase.ACTUAL),
                null, null, true);
        assertEquals(0, bd("20000").compareTo(out.getBase()));
        assertEquals(0, bd("2400").compareTo(out.getEmployeePf()));
        assertEquals(0, bd("2000").compareTo(out.getEmployerPf().getTotal12()));
        assertEquals(0, bd("2000").compareTo(out.getEmployerPf().getEps().add(out.getEmployerPf().getEpf())));
    }

    @Test
    @DisplayName("Employer bears everything above the PF ceiling: employee 0, employer 12")
    void pfEmployerBearsAboveCeiling() {
        var out = StatutoryCalculator.pf(bd("20000"), pf("3.67", "8.33", "0", "12", AboveCeilingBase.CEILING),
                null, null, true);
        assertEquals(0, BigDecimal.ZERO.compareTo(out.getEmployeePf()));
        assertEquals(0, bd("1800").compareTo(out.getEmployerPf().getTotal12()));
    }

    @Test
    @DisplayName("The employer total is read from the master, not a hardcoded 12%")
    void employerTotalIsNotHardcoded() {
        // within-limit employer = 2.00 + 8.00 = 10, so 10% of 10,000 = 1,000
        var out = StatutoryCalculator.pf(bd("10000"), pf("2", "8", "12", "10", AboveCeilingBase.CEILING),
                null, null, true);
        assertEquals(0, bd("1000").compareTo(out.getEmployerPf().getTotal12()));
    }

    @Test
    @DisplayName("ESI below the minimum: the employer bears both shares")
    void esiBelowMinimumEmployerBearsBoth() {
        var out = StatutoryCalculator.esi(bd("2400"), bd("2400"),
                esi("0", "0", AboveCeilingBase.ACTUAL, "0", "4"), null, null, true);
        assertEquals(0, BigDecimal.ZERO.compareTo(out.getEmployeeEsi()));
        assertEquals(0, bd("96").compareTo(out.getEmployerEsi()));
    }

    @Test
    @DisplayName("ESI below the minimum can be configured to charge nobody")
    void esiBelowMinimumConfiguredToZero() {
        var out = StatutoryCalculator.esi(bd("2400"), bd("2400"),
                esi("0", "0", AboveCeilingBase.ACTUAL, "0", "0"), null, null, true);
        assertEquals(0, BigDecimal.ZERO.compareTo(out.getEmployeeEsi()));
        assertEquals(0, BigDecimal.ZERO.compareTo(out.getEmployerEsi()));
    }

    @Test
    @DisplayName("ESI above the ceiling with 0 / 0 rates charges nobody (today's behaviour)")
    void esiAboveCeilingExempt() {
        var out = StatutoryCalculator.esi(bd("25000"), bd("25000"),
                esi("0", "0", AboveCeilingBase.ACTUAL, "0", "4"), null, null, true);
        assertTrue(out.isExemptAboveCeiling());
        assertEquals(0, BigDecimal.ZERO.compareTo(out.getEmployeeEsi()));
        assertEquals(0, BigDecimal.ZERO.compareTo(out.getEmployerEsi()));
    }

    @Test
    @DisplayName("ESI above the ceiling: employer pays 3.25% on the actual wage")
    void esiAboveCeilingEmployerOnly() {
        var out = StatutoryCalculator.esi(bd("25000"), bd("25000"),
                esi("0", "3.25", AboveCeilingBase.ACTUAL, "0", "4"), null, null, true);
        assertEquals(0, BigDecimal.ZERO.compareTo(out.getEmployeeEsi()));
        assertEquals(0, bd("813").compareTo(out.getEmployerEsi())); // CEILING(812.50)
    }

    @Test
    @DisplayName("ESI above the ceiling on the ceiling amount: rates apply to 21,000")
    void esiAboveCeilingOnCeilingAmount() {
        var out = StatutoryCalculator.esi(bd("25000"), bd("25000"),
                esi("0.75", "3.25", AboveCeilingBase.CEILING, "0", "4"), null, null, true);
        assertEquals(0, bd("21000").compareTo(out.getBase()));
        assertEquals(0, bd("158").compareTo(out.getEmployeeEsi()));  // CEILING(157.50)
        assertEquals(0, bd("683").compareTo(out.getEmployerEsi()));  // CEILING(682.50)
    }

    @Test
    @DisplayName("Mid-month change: each half applies its own tier rates")
    void midMonthBlendAcrossTiers() {
        // Old norms: nobody pays above the ceiling. New norms: the employer pays 3.25%.
        var out = StatutoryCalculator.esi(bd("25000"), bd("25000"),
                esi("0", "0", AboveCeilingBase.ACTUAL, "0", "4"),
                esi("0", "3.25", AboveCeilingBase.ACTUAL, "0", "4"), new BigDecimal("0.5"), true);
        assertEquals(0, BigDecimal.ZERO.compareTo(out.getEmployeeEsi()));
        assertEquals(0, bd("407").compareTo(out.getEmployerEsi())); // CEILING(0.5 x 812.50 = 406.25)
    }
}
