package com.jeevantech.payroll.service.salary.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("PF / ESI that starts or stops part-way through the month")
class EligibilityWindowTest {

    private static final LocalDate SEP_1 = LocalDate.of(2026, 9, 1);
    private static final LocalDate SEP_30 = LocalDate.of(2026, 9, 30);

    private static BigDecimal bd(String s) { return new BigDecimal(s); }

    // ── the date arithmetic ──────────────────────────────────────────────────

    @Test
    @DisplayName("eligible from the 18th of a 30-day month = 13 days (18..30 inclusive)")
    void fromTheEighteenth() {
        var s = EligibilityWindow.share(SEP_1, SEP_30, LocalDate.of(2026, 9, 18), null);
        assertEquals(13, s.eligibleDays());
        assertEquals(30, s.periodDays());
        assertTrue(s.partial());
    }

    @Test
    @DisplayName("no dates = covered for the whole period, exactly as before")
    void noDatesIsWholePeriod() {
        var s = EligibilityWindow.share(SEP_1, SEP_30, null, null);
        assertEquals(30, s.eligibleDays());
        assertFalse(s.partial());
    }

    @Test
    @DisplayName("a start date before the month, or an end date after it, changes nothing")
    void datesOutsideThePeriodAreIgnored() {
        var s = EligibilityWindow.share(SEP_1, SEP_30, LocalDate.of(2025, 1, 1), LocalDate.of(2027, 1, 1));
        assertEquals(30, s.eligibleDays());
    }

    @Test
    @DisplayName("covered only up to the 10th = 10 days")
    void untilTheTenth() {
        assertEquals(10, EligibilityWindow.share(SEP_1, SEP_30, null, LocalDate.of(2026, 9, 10)).eligibleDays());
    }

    @Test
    @DisplayName("a start date after the month, or an end date before it, covers nothing")
    void notCoveredAtAll() {
        assertTrue(EligibilityWindow.share(SEP_1, SEP_30, LocalDate.of(2026, 10, 1), null).none());
        assertTrue(EligibilityWindow.share(SEP_1, SEP_30, null, LocalDate.of(2026, 8, 31)).none());
    }

    @Test
    @DisplayName("a joiner on the 20th (11 days) who is covered from the 18th is covered for all 11")
    void joinerWindowIsRespected() {
        var s = EligibilityWindow.share(LocalDate.of(2026, 9, 20), SEP_30, LocalDate.of(2026, 9, 18), null);
        assertEquals(11, s.eligibleDays());
        assertFalse(s.partial());
        assertEquals(6, EligibilityWindow.share(LocalDate.of(2026, 9, 20), SEP_30, LocalDate.of(2026, 9, 25), null).eligibleDays());
    }

    @Test
    @DisplayName("scale multiplies first and divides once; a full period is untouched")
    void scaleIsExact() {
        assertEquals(0, bd("5633.333333").compareTo(EligibilityWindow.scale(bd("13000"), 13, 30)));
        assertEquals(bd("13000"), EligibilityWindow.scale(bd("13000"), 30, 30));
        assertEquals(bd("13000"), EligibilityWindow.scale(bd("13000"), null, null));
    }

    // ── a full salary calculation for the scenario ───────────────────────────

    private static final BenefitNormsSnapshot PF_NORMS = new BenefitNormsSnapshot(
            "PF", BigDecimal.ZERO, bd("15000"), bd("12"), bd("3.67"), bd("8.33"), bd("0.5"), bd("0.5"),
            BigDecimal.ZERO, LocalDate.of(2020, 8, 1));
    private static final BenefitNormsSnapshot ESI_NORMS = new BenefitNormsSnapshot(
            "ESI", bd("2600"), bd("21000"), bd("0.75"), bd("3.25"), BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, LocalDate.of(2019, 7, 1));

    /** BASIC + DA are PF and ESI; HRA and SI are ESI only; WA neither. A full 30-day month, all worked. */
    private static SalaryComputationInput.SalaryComputationInputBuilder fullMonth(String basic, String da) {
        return SalaryComputationInput.builder()
                .empNo("T1").salaryType(SalaryType.MONTHLY).calculationType(CalculationType.ACTUAL_MONTH_DAYS)
                .components(List.of(
                        PayComponent.of("BASIC", basic, true, true), PayComponent.of("DA", da, true, true),
                        PayComponent.of("HRA", "5000", false, true), PayComponent.of("WA", "1000", false, false),
                        PayComponent.of("SI", "1000", false, true)))
                .days(AttendanceDays.reconcile(bd("30"), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, 30))
                .pfEligible(true).esiEligible(true).pfNorms(PF_NORMS).esiNorms(ESI_NORMS);
    }

    @Test
    @DisplayName("covered all month: PF 12% of 13,000 = 1,560 and ESI 0.75% of 19,000 = 143 (the baseline)")
    void baseline() {
        var r = SalaryFormula.compute(fullMonth("7000", "6000").build());
        assertEquals(0, bd("1560").compareTo(r.getPfEmployee()));
        assertEquals(0, bd("143").compareTo(r.getEsiEmployee()));
    }

    @Test
    @DisplayName("PF covers only 13 of 30 days: 12% of 13,000 x 13/30 = 676, and ESI is untouched")
    void pfFromTheEighteenth() {
        var r = SalaryFormula.compute(fullMonth("7000", "6000").pfEligibleDays(13).pfPeriodDays(30).build());
        assertEquals(0, bd("676").compareTo(r.getPfEmployee()));
        assertEquals(0, bd("143").compareTo(r.getEsiEmployee()), "ESI was not changed");
        assertEquals(0, bd("13000").compareTo(r.getPfBaseUncapped()), "the earned base is still reported in full");
    }

    @Test
    @DisplayName("ESI covers only 13 of 30 days: 0.75% of 19,000 x 13/30 = 61.75, rounded up to 62")
    void esiFromTheEighteenth() {
        var r = SalaryFormula.compute(fullMonth("7000", "6000").esiEligibleDays(13).esiPeriodDays(30).build());
        assertEquals(0, bd("62").compareTo(r.getEsiEmployee()));
        assertEquals(0, bd("1560").compareTo(r.getPfEmployee()), "PF was not changed");
    }

    @Test
    @DisplayName("the ceiling is applied AFTER the share: 20,000 x 13/30 = 8,666.67 is under 15,000, so PF = 1,040 (not 780)")
    void ceilingAfterShare() {
        var r = SalaryFormula.compute(fullMonth("12000", "8000").pfEligibleDays(13).pfPeriodDays(30).build());
        assertEquals(0, bd("1040").compareTo(r.getPfEmployee()));
        assertFalse(r.isPfCapApplied());
    }

    @Test
    @DisplayName("a share can still hit the ceiling: 40,000 x 20/30 = 26,667 is capped to 15,000 -> PF 1,800")
    void shareCanStillBeCapped() {
        var r = SalaryFormula.compute(fullMonth("22000", "18000").pfEligibleDays(20).pfPeriodDays(30).build());
        assertEquals(0, bd("1800").compareTo(r.getPfEmployee()));
        assertTrue(r.isPfCapApplied());
    }

    @Test
    @DisplayName("not covered at all in the period: no PF and no employer PF")
    void notCovered() {
        var r = SalaryFormula.compute(fullMonth("7000", "6000").pfEligibleDays(0).pfPeriodDays(30).build());
        assertEquals(0, BigDecimal.ZERO.compareTo(r.getPfEmployee()));
        assertEquals(0, BigDecimal.ZERO.compareTo(r.getPfEmployerCost()));
    }

    @Test
    @DisplayName("net pay rises by exactly the PF not deducted for the days before eligibility")
    void netReflectsTheShare() {
        var whole = SalaryFormula.compute(fullMonth("7000", "6000").build());
        var part = SalaryFormula.compute(fullMonth("7000", "6000").pfEligibleDays(13).pfPeriodDays(30).build());
        assertEquals(0, whole.getNetPay().add(bd("1560").subtract(bd("676"))).compareTo(part.getNetPay()));
    }
}
