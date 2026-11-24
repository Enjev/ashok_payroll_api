package com.jeevantech.payroll.service.salary.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@DisplayName("Salary formula: Earned Leave encashment")
class SalaryFormulaElEncashmentTest {

    private static final BenefitNormsSnapshot PF_NORMS = new BenefitNormsSnapshot(
            "PF", new BigDecimal("0"), new BigDecimal("15000"),
            new BigDecimal("12"), new BigDecimal("3.67"), new BigDecimal("8.33"),
            new BigDecimal("0.5"), new BigDecimal("0.5"), new BigDecimal("0"),
            LocalDate.of(2020, 8, 1));

    private static final BenefitNormsSnapshot ESI_NORMS = new BenefitNormsSnapshot(
            "ESI", new BigDecimal("2600"), new BigDecimal("21000"),
            new BigDecimal("0.75"), new BigDecimal("3.25"), new BigDecimal("0"),
            new BigDecimal("0"), new BigDecimal("0"), new BigDecimal("0"),
            LocalDate.of(2019, 7, 1));

    private static BigDecimal bd(String s) { return new BigDecimal(s); }

    private static SalaryComputationInput.SalaryComputationInputBuilder base() {
        // A full 30-day month, all worked.
        AttendanceDays days = AttendanceDays.reconcile(bd("30"), bd("0"), bd("0"), bd("0"), bd("0"), 30);
        return SalaryComputationInput.builder()
                .empNo("EL1")
                .salaryType(SalaryType.MONTHLY)
                .calculationType(CalculationType.ACTUAL_MONTH_DAYS)
                .components(List.of(
                        PayComponent.of("BASIC", "7000", true, true),
                        PayComponent.of("DA", "6000", true, true),
                        PayComponent.of("HRA", "5000", false, true)))
                .days(days)
                .pfEligible(true).esiEligible(true)
                .pfNorms(PF_NORMS).esiNorms(ESI_NORMS);
    }

    @Test
    @DisplayName("EL encashment adds to total earnings and net pay by exactly its amount")
    void raisesEarningsAndNet() {
        SalaryComputationResult without = SalaryFormula.compute(base().build());
        SalaryComputationResult with = SalaryFormula.compute(base().elEncashmentTotal(bd("2500")).build());

        assertEquals(0, with.getTotalEarnings().subtract(without.getTotalEarnings()).compareTo(bd("2500")));
        assertEquals(0, with.getNetPay().subtract(without.getNetPay()).compareTo(bd("2500")));
        assertEquals(0, with.getElEncashmentTotal().compareTo(bd("2500")));
    }

    @Test
    @DisplayName("EL encashment never joins the PF or ESI base, so PF and ESI do not change")
    void leavesStatutoryFiguresUntouched() {
        SalaryComputationResult without = SalaryFormula.compute(base().build());
        SalaryComputationResult with = SalaryFormula.compute(base().elEncashmentTotal(bd("9000")).build());

        assertEquals(0, with.getPfBase().compareTo(without.getPfBase()));
        assertEquals(0, with.getEsiBase().compareTo(without.getEsiBase()));
        assertEquals(0, with.getPfEmployee().compareTo(without.getPfEmployee()));
        assertEquals(0, with.getEsiEmployee().compareTo(without.getEsiEmployee()));
        assertEquals(0, with.getPfEmployerCost().compareTo(without.getPfEmployerCost()));
        assertEquals(0, with.getEsiEmployer().compareTo(without.getEsiEmployer()));
    }

    @Test
    @DisplayName("an incentive of the same size DOES move ESI, which is the contrast EL is built to avoid")
    void incentiveContrast() {
        SalaryComputationResult base = SalaryFormula.compute(base().build());
        SalaryComputationResult incentive = SalaryFormula.compute(base().incentiveTotal(bd("1000")).build());
        // Guard against the test passing vacuously: ESI base moves for an incentive, so the unchanged
        // ESI base in the previous test really is the EL rule at work.
        assertEquals(1, incentive.getEsiBase().compareTo(base.getEsiBase()));
    }

    @Test
    @DisplayName("no grant means zero EL on the result")
    void noGrant() {
        assertEquals(0, SalaryFormula.compute(base().build()).getElEncashmentTotal().compareTo(BigDecimal.ZERO));
    }
}
