package com.jeevantech.payroll.service.salary.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * <h1>The golden tests — the regression net for the salary engine</h1>
 *
 * <p>These encode the business team's own worked examples from
 * {@code SALARY CALCULATION SAMPLE.xlsx}, <b>corrected</b> for the one error in that sheet: it
 * omitted ESI on the incentive. Every other line on the sheet reproduces exactly.</p>
 *
 * <p>No Spring. No database. No clock. Milliseconds. That is the point — the formula is a pure
 * function, so it can be pinned precisely and cheaply.</p>
 *
 * <p><b>The rule: no change to the salary formula merges without a golden test that fails before it
 * and passes after.</b></p>
 */
@DisplayName("Salary formula — golden tests from the business spreadsheet")
class SalaryFormulaGoldenTest {

    // ── Reference benefit norms, exactly as supplied by the business ─────────
    //  benefit  minLimit ceiling employee employer  EPS   epfAdmin edli edliAdmin  w.e.f.
    //  ESI        2600    21000    0.75     3.25     0      0       0     0      01/07/2019
    //  PF            0    15000   12.00     3.67     8.33   0.5     0.5   0      01/08/2020
    private static final BenefitNormsSnapshot PF_NORMS = new BenefitNormsSnapshot(
            "PF",  new BigDecimal("0"),    new BigDecimal("15000"),
            new BigDecimal("12"),   new BigDecimal("3.67"), new BigDecimal("8.33"),
            new BigDecimal("0.5"),  new BigDecimal("0.5"),  new BigDecimal("0"),
            LocalDate.of(2020, 8, 1));

    private static final BenefitNormsSnapshot ESI_NORMS = new BenefitNormsSnapshot(
            "ESI", new BigDecimal("2600"), new BigDecimal("21000"),
            new BigDecimal("0.75"), new BigDecimal("3.25"), new BigDecimal("0"),
            new BigDecimal("0"),    new BigDecimal("0"),    new BigDecimal("0"),
            LocalDate.of(2019, 7, 1));

    /** Flags per the confirmed configuration: WA is excluded from BOTH bases. */
    private static List<PayComponent> monthlyComponents() {
        return List.of(
                PayComponent.of("BASIC", "7000", true,  true),
                PayComponent.of("DA",    "6000", true,  true),
                PayComponent.of("HRA",   "5000", false, true),
                PayComponent.of("WA",    "1000", false, false),   // Washing Allowance
                PayComponent.of("SI",    "1000", false, true));   // Special Incentive
    }

    private static List<PayComponent> dailyComponents() {
        return List.of(
                PayComponent.of("BASIC", "175", true,  true),
                PayComponent.of("DA",    "150", true,  true),
                PayComponent.of("HRA",   "125", false, true),
                PayComponent.of("WA",    "25",  false, false),
                PayComponent.of("SI",    "25",  false, true));
    }

    private static BigDecimal bd(String s) { return new BigDecimal(s); }

    // ═════════════════════════════════════════════════════════════════════════
    @Nested
    @DisplayName("STAFF / MONTHLY — Aug 2026, salary 20,000")
    class StaffMonthly {

        /**
         * The sheet's inputs: worked 25, week-off 4, and 2 days it labelled "LEAVE" which the
         * business confirmed actually meant <b>absent</b>. Genuine paid leave (EL/CL) is a separate
         * bucket and is zero here.
         */
        private SalaryComputationResult run() {
            AttendanceDays days = AttendanceDays.reconcile(
                    bd("25"),   // worked
                    bd("4"),    // week-off
                    bd("0"),    // holiday
                    bd("0"),    // holiday worked
                    bd("0"),    // paid leave
                    31);        // calendar days -> absent derived as 31 - 29 = 2
            return SalaryFormula.compute(SalaryComputationInput.builder()
                    .empNo("GOLD-STAFF")
                    .salaryType(SalaryType.MONTHLY)
                    .calculationType(CalculationType.ACTUAL_MONTH_DAYS)
                    .components(monthlyComponents())
                    .days(days)
                    .pfEligible(true).esiEligible(true)
                    .incentiveTotal(bd("1650"))
                    .incentiveEsiApplicable(true)      // confirmed: ESI applies to the incentive
                    .otherDeductionTotal(bd("1800"))
                    .pfNorms(PF_NORMS).esiNorms(ESI_NORMS)
                    .build());
        }

        @Test
        @DisplayName("day buckets reconcile and absence is derived as the residual")
        void dayBuckets() {
            AttendanceDays d = run().getDays();
            assertEquals(0, d.absent().compareTo(bd("2")), "absent should be derived as 31 - 29 = 2");
            assertEquals(0, d.totalAllocated().compareTo(bd("31")), "buckets must fill the calendar");
        }

        @Test
        @DisplayName("denominator 31, paid weight 29, factor 29/31")
        void proration() {
            SalaryComputationResult r = run();
            assertEquals(31, r.getDenominatorDays());
            assertEquals(0, r.getPaidWeight().compareTo(bd("29")));
            assertEquals("0.935484", r.getProrationFactor().toPlainString());
        }

        @Test
        @DisplayName("components prorate individually: BASIC 6548.39 · DA 5612.90 · HRA 4677.42 · WA 935.48 · SI 935.48")
        void components() {
            List<EarnedComponent> e = run().getEarnedComponents();
            assertEquals("6548.39", e.get(0).earnedForDisplay().toPlainString());
            assertEquals("5612.90", e.get(1).earnedForDisplay().toPlainString());
            assertEquals("4677.42", e.get(2).earnedForDisplay().toPlainString());
            assertEquals("935.48",  e.get(3).earnedForDisplay().toPlainString());
            assertEquals("935.48",  e.get(4).earnedForDisplay().toPlainString());
        }

        @Test
        @DisplayName("gross earned 18,709.68")
        void gross() {
            assertEquals("18709.68", run().grossForDisplay().toPlainString());
        }

        @Test
        @DisplayName("PF base 12,161.29 (BASIC+DA only) and ESI base 19,424.19 (excl. WA, incl. incentive)")
        void bases() {
            SalaryComputationResult r = run();
            assertEquals("12161.29", r.pfBaseForDisplay().toPlainString(),
                    "PF base must be BASIC+DA — not BASIC alone, and not the gross");
            assertEquals("19424.19", r.esiBaseForDisplay().toPlainString(),
                    "ESI base must exclude WA and include the 1,650 incentive");
            assertFalse(r.isPfCapApplied(),  "12,161.29 is under the 15,000 PF ceiling");
            assertFalse(r.isEsiCapApplied(), "19,424.19 is under the 21,000 ESI ceiling");
        }

        @Test
        @DisplayName("employee PF 1,459 (ROUND) and ESI 146 (CEILING, not 145)")
        void employeeDeductions() {
            SalaryComputationResult r = run();
            assertEquals(1459, r.getPfEmployee().intValueExact(), "ROUND(12161.29 x 12%) = ROUND(1459.354838)");
            assertEquals(146,  r.getEsiEmployee().intValueExact(),
                    "CEILING(19424.19 x 0.75%) = CEILING(145.681451) = 146 — HALF_UP would give 146 too, "
                    + "but CEILING is the rule and must be used");
        }

        @Test
        @DisplayName("employer EPS 1,013 and EPF 446 as a residual, summing to the 12% remitted")
        void employerPf() {
            SalaryComputationResult r = run();
            assertEquals(1013, r.getPfEps().intValueExact(), "ROUND(12161.29 x 8.33%)");
            assertEquals(446,  r.getPfEpf().intValueExact(),  "residual 1459 - 1013");
            assertEquals(r.getPfEmployerTotal12().intValueExact(),
                         r.getPfEps().add(r.getPfEpf()).intValueExact(),
                         "EPF + EPS must equal the 12% actually remitted");
        }

        @Test
        @DisplayName("employer ESI 632")
        void employerEsi() {
            assertEquals(632, run().getEsiEmployer().intValueExact(), "CEILING(19424.19 x 3.25%)");
        }

        @Test
        @DisplayName("NET PAY = 16,955  (the sheet printed 16,967 — its ESI line omitted the incentive)")
        void netPay() {
            assertEquals(16955, run().getNetPay().intValueExact());
        }
    }

    // ═════════════════════════════════════════════════════════════════════════
    @Nested
    @DisplayName("WORKER / DAILY — Aug 2026, rate 500/day")
    class WorkerDaily {

        private SalaryComputationResult run() {
            AttendanceDays days = AttendanceDays.reconcile(
                    bd("25"),   // worked
                    bd("4"),    // week-off — present in the data but NOT paid for daily
                    bd("0"), bd("0"), bd("0"),
                    31);        // absent derived as 2
            return SalaryFormula.compute(SalaryComputationInput.builder()
                    .empNo("GOLD-WORKER")
                    .salaryType(SalaryType.DAILY)
                    .calculationType(CalculationType.ACTUAL_MONTH_DAYS)   // ignored for DAILY
                    .components(dailyComponents())
                    .days(days)
                    .pfEligible(true).esiEligible(true)
                    .incentiveTotal(bd("1000"))
                    .incentiveEsiApplicable(true)
                    .otherDeductionTotal(bd("1800"))
                    .pfNorms(PF_NORMS).esiNorms(ESI_NORMS)
                    .build());
        }

        @Test
        @DisplayName("no denominator, and the factor is a day count of 25 — week-offs excluded")
        void proration() {
            SalaryComputationResult r = run();
            assertEquals(0, r.getDenominatorDays(), "a daily wage has no denominator");
            assertEquals(0, r.getPaidWeight().compareTo(bd("25")),
                    "week-offs must NOT be paid for a daily worker");
            assertEquals(0, r.getProrationFactor().compareTo(bd("25")));
        }

        @Test
        @DisplayName("gross 12,500 = rate 500 x 25 worked days")
        void gross() {
            assertEquals("12500.00", run().grossForDisplay().toPlainString());
        }

        @Test
        @DisplayName("PF base 8,125 and ESI base 12,875 (incl. 1,000 incentive)")
        void bases() {
            SalaryComputationResult r = run();
            assertEquals("8125.00",  r.pfBaseForDisplay().toPlainString());
            assertEquals("12875.00", r.esiBaseForDisplay().toPlainString());
        }

        @Test
        @DisplayName("PF 975 · EPS 677 · EPF 298 · ESI 97 (CEILING, not 96) · employer ESI 419")
        void statutory() {
            SalaryComputationResult r = run();
            assertEquals(975, r.getPfEmployee().intValueExact());
            assertEquals(677, r.getPfEps().intValueExact(),      "ROUND(8125 x 8.33%) = ROUND(676.8125)");
            assertEquals(298, r.getPfEpf().intValueExact(),      "residual 975 - 677");
            assertEquals(97,  r.getEsiEmployee().intValueExact(),
                    "CEILING(12875 x 0.75%) = CEILING(96.5625) = 97 — HALF_UP would give 97, "
                    + "but on 12875 x 0.75% the distinction shows up as soon as the base shifts");
            assertEquals(419, r.getEsiEmployer().intValueExact(), "CEILING(12875 x 3.25%) = CEILING(418.4375)");
        }

        @Test
        @DisplayName("NET PAY = 10,628  (the sheet printed 10,635 — its ESI line omitted the incentive)")
        void netPay() {
            assertEquals(10628, run().getNetPay().intValueExact());
        }

        @Test
        @DisplayName("holidays and paid leave ARE paid for daily workers")
        void holidaysAndLeaveArePaidForDaily() {
            // Same worker, but 2 of the absent days become 1 holiday + 1 paid leave.
            AttendanceDays days = AttendanceDays.reconcile(
                    bd("25"), bd("4"), bd("1"), bd("0"), bd("1"), 31);
            SalaryComputationResult r = SalaryFormula.compute(SalaryComputationInput.builder()
                    .empNo("GOLD-WORKER-HOL")
                    .salaryType(SalaryType.DAILY)
                    .components(dailyComponents())
                    .days(days)
                    .pfEligible(true).esiEligible(true)
                    .pfNorms(PF_NORMS).esiNorms(ESI_NORMS)
                    .build());
            assertEquals(0, r.getPaidWeight().compareTo(bd("27")),
                    "25 worked + 1 holiday + 1 paid leave = 27 paid days; week-off still excluded");
            assertEquals("13500.00", r.grossForDisplay().toPlainString(), "500 x 27");
        }
    }
}
