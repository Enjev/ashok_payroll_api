package com.jeevantech.payroll.service.salary.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Edge cases the business spreadsheet never showed, plus the structural invariants that must hold
 * for any input.
 *
 * <p>The golden tests pin the two happy paths. These pin the boundaries — holiday double wages,
 * both statutory caps, one-sided eligibility, a fully absent month, half-days, mid-month joiners,
 * and the reconciliation guard. Between them they are the reason a future change to the formula
 * cannot quietly move money.</p>
 */
@DisplayName("Salary formula — edge cases and invariants")
class SalaryFormulaEdgeCaseTest {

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

    private static BigDecimal bd(String s) { return new BigDecimal(s); }

    /** BASIC+DA are PF+ESI; HRA and SI are ESI-only; WA is neither. */
    private static List<PayComponent> components(String basic, String da, String hra, String wa, String si) {
        return List.of(
                PayComponent.of("BASIC", basic, true,  true),
                PayComponent.of("DA",    da,    true,  true),
                PayComponent.of("HRA",   hra,   false, true),
                PayComponent.of("WA",    wa,    false, false),
                PayComponent.of("SI",    si,    false, true));
    }

    private static SalaryComputationInput.SalaryComputationInputBuilder base() {
        return SalaryComputationInput.builder()
                .salaryType(SalaryType.MONTHLY)
                .calculationType(CalculationType.ACTUAL_MONTH_DAYS)
                .components(components("7000", "6000", "5000", "1000", "1000"))
                .pfEligible(true).esiEligible(true)
                .pfNorms(PF_NORMS).esiNorms(ESI_NORMS);
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  Holiday double wages
    // ═════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("a worked holiday pays 2x, and the factor may legitimately exceed 1.0")
    void holidayWorkedPaysDouble() {
        // worked 23 + week-off 5 + holiday 1 + holiday-WORKED 1 + paid leave 1 = 31, absent 0
        // P = 23 + 5 + 1 + (2*1) + 1 = 32,  D = 31  ->  f = 32/31 = 1.032258
        AttendanceDays days = AttendanceDays.reconcile(bd("23"), bd("5"), bd("1"), bd("1"), bd("1"), 31);
        SalaryComputationResult r = SalaryFormula.compute(base().empNo("DW").days(days).build());

        assertEquals(0, r.getDays().absent().compareTo(BigDecimal.ZERO));
        assertEquals(0, r.getPaidWeight().compareTo(bd("32")), "the worked holiday contributes 2.0");
        assertEquals(31, r.getDenominatorDays(), "the worked holiday counts ONCE in D");
        assertTrue(r.getProrationFactor().compareTo(BigDecimal.ONE) > 0,
                "f must be allowed above 1.0 — clamping would delete the double-wage entitlement");
        assertEquals("20645.16", r.grossForDisplay().toPlainString(), "20000 * 32/31");
        assertTrue(r.getNotes().stream().anyMatch(n -> n.contains("double wages")),
                "the premium should be explained in the notes");
    }

    @Test
    @DisplayName("PF and ESI apply to the double-wage premium too")
    void doubleWagePremiumIsStatutory() {
        AttendanceDays plain = AttendanceDays.reconcile(bd("24"), bd("5"), bd("2"), bd("0"), bd("0"), 31);
        AttendanceDays withDw = AttendanceDays.reconcile(bd("24"), bd("5"), bd("1"), bd("1"), bd("0"), 31);

        BigDecimal pfPlain = SalaryFormula.compute(base().empNo("A").days(plain).build()).getPfBase();
        BigDecimal pfDw    = SalaryFormula.compute(base().empNo("B").days(withDw).build()).getPfBase();

        assertTrue(pfDw.compareTo(pfPlain) > 0,
                "working a holiday raises the PF base, because the premium is part of wages");
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  Statutory ceilings — flat caps on the earned base
    // ═════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("PF base is capped flat at the ceiling, NOT prorated")
    void pfCapIsFlatNotProrated() {
        // BASIC+DA contracted 20,000 -> earned 18,709.68 at 29/31, which exceeds the 15,000 ceiling.
        AttendanceDays days = AttendanceDays.reconcile(bd("25"), bd("4"), bd("0"), bd("0"), bd("0"), 31);
        SalaryComputationResult r = SalaryFormula.compute(base()
                .empNo("CAP-PF")
                .components(components("12000", "8000", "0", "0", "0"))
                .days(days)
                .build());

        assertTrue(r.isPfCapApplied());
        assertEquals("15000.00", r.pfBaseForDisplay().toPlainString(),
                "flat cap — NOT 15000 * 29/31 = 14032.26");
        assertEquals(1800, r.getPfEmployee().intValueExact(), "12% of the full 15,000");
        assertTrue(r.getNotes().stream().anyMatch(n -> n.contains("PF base capped")));
    }

    @Test
    @DisplayName("at exactly the PF cap, EPF is the residual 550 — not the direct-percentage 551")
    void epfResidualAtTheCap() {
        AttendanceDays days = AttendanceDays.reconcile(bd("25"), bd("4"), bd("0"), bd("0"), bd("0"), 31);
        SalaryComputationResult r = SalaryFormula.compute(base()
                .empNo("RESIDUAL")
                .components(components("12000", "8000", "0", "0", "0"))
                .days(days)
                .build());

        assertEquals(1800, r.getPfEmployerTotal12().intValueExact());
        assertEquals(1250, r.getPfEps().intValueExact(), "ROUND(15000 x 8.33%) = ROUND(1249.50)");
        assertEquals(550,  r.getPfEpf().intValueExact(),
                "residual 1800 - 1250 = 550; a direct 3.67% would give ROUND(550.50) = 551 "
                + "and 551 + 1250 = 1801 would not reconcile with the 12% remitted");
        assertEquals(r.getPfEmployerTotal12(), r.getPfEps().add(r.getPfEpf()));
    }

    @Test
    @DisplayName("above the ESI ceiling on full-month contracted pay: no ESI at all, employee or employer")
    void aboveEsiCeilingMeansNoEsi() {
        // ESI-flagged components contracted 30,000 a month (BASIC + DA + HRA), full attendance.
        AttendanceDays days = AttendanceDays.reconcile(bd("27"), bd("4"), bd("0"), bd("0"), bd("0"), 31);
        SalaryComputationResult r = SalaryFormula.compute(base()
                .empNo("CAP-ESI")
                .components(components("10000", "10000", "10000", "0", "0"))
                .days(days)
                .build());

        assertEquals(0, r.getEsiEmployee().signum(), "above 21,000 the employee is outside ESI");
        assertEquals(0, r.getEsiEmployer().signum(), "and the employer pays no ESI either");
        assertEquals(0, r.getEsiBase().signum());
        assertTrue(r.getNotes().stream().anyMatch(n -> n.contains("exceeds the ESI ceiling")));
    }

    @Test
    @DisplayName("MONTHLY: contracted ESI pay at or under 21,000 still pays ESI; over it does not, even with LOP")
    void monthlyCeilingTestIsOnContractedPayNotEarnedPay() {
        // 7000+6000+5000+1000 (SI) = 19,000 ESI-flagged -> under the ceiling -> ESI applies.
        AttendanceDays full = AttendanceDays.reconcile(bd("27"), bd("4"), bd("0"), bd("0"), bd("0"), 31);
        SalaryComputationResult under = SalaryFormula.compute(base().empNo("UNDER").days(full).build());
        assertTrue(under.getEsiEmployee().signum() > 0);

        // 25,000 ESI-flagged contracted, but only 10 worked days: earned is far below 21,000, yet
        // the employee is above the ceiling on contracted pay, so still no ESI.
        AttendanceDays lop = AttendanceDays.reconcile(bd("10"), bd("4"), bd("0"), bd("0"), bd("0"), 31);
        SalaryComputationResult over = SalaryFormula.compute(base()
                .empNo("OVER-LOP")
                .components(components("10000", "8000", "7000", "0", "0"))
                .days(lop)
                .build());
        assertEquals(0, over.getEsiEmployee().signum(), "absence must not bring them back under the ceiling");
        assertEquals(0, over.getEsiEmployer().signum());
    }

    @Test
    @DisplayName("DAILY: ESI-flagged daily rate x 26 decides it — 800/day (20,800) pays ESI, 820/day (21,320) does not")
    void dailyCeilingTestUsesRateTimes26() {
        AttendanceDays days = AttendanceDays.reconcile(bd("26"), bd("0"), bd("0"), bd("0"), bd("0"), 30);

        SalaryComputationResult atLimit = SalaryFormula.compute(base()
                .empNo("D-UNDER").salaryType(SalaryType.DAILY)
                .components(components("300", "300", "200", "0", "0"))   // 800/day -> 20,800
                .days(days).build());
        assertTrue(atLimit.getEsiEmployee().signum() > 0, "20,800 is under the ceiling");

        SalaryComputationResult over = SalaryFormula.compute(base()
                .empNo("D-OVER").salaryType(SalaryType.DAILY)
                .components(components("300", "300", "220", "0", "0"))   // 820/day -> 21,320
                .days(days).build());
        assertEquals(0, over.getEsiEmployee().signum(), "21,320 is over the ceiling");
        assertEquals(0, over.getEsiEmployer().signum());

        // Few days worked, so earnings are far under 21,000, but the contracted pay is over it.
        AttendanceDays few = AttendanceDays.reconcile(bd("8"), bd("0"), bd("0"), bd("0"), bd("0"), 30);
        SalaryComputationResult overFewDays = SalaryFormula.compute(base()
                .empNo("D-OVER-FEW").salaryType(SalaryType.DAILY)
                .components(components("300", "300", "220", "0", "0"))
                .days(few).build());
        assertEquals(0, overFewDays.getEsiEmployee().signum(), "judged on contracted pay, not attendance");
    }

    @Test
    @DisplayName("TODO(R12): ESI's minimum of 2,600 is deliberately NOT applied yet")
    void esiMinimumIsNotAppliedYet() {
        // 5 worked days on a small salary -> ESI base well under 2,600.
        AttendanceDays days = AttendanceDays.reconcile(bd("5"), bd("0"), bd("0"), bd("0"), bd("0"), 31);
        SalaryComputationResult r = SalaryFormula.compute(base()
                .empNo("MIN-ESI")
                .components(components("350", "300", "250", "50", "50"))
                .days(days)
                .build());

        assertTrue(r.getEsiBase().compareTo(bd("2600")) < 0, "base is under the configured minimum");
        assertEquals(0, r.getEsiBase().compareTo(r.getEsiBaseUncapped()),
                "the minimum must NOT floor the base — R12 is deferred, and this test locks that in "
                + "so applying it later is a visible, deliberate change");
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  Eligibility — the only statutory gate
    // ═════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("PF-eligible but not ESI-eligible: PF deducted, ESI zero, and the reason is noted")
    void pfOnly() {
        AttendanceDays days = AttendanceDays.reconcile(bd("27"), bd("4"), bd("0"), bd("0"), bd("0"), 31);
        SalaryComputationResult r = SalaryFormula.compute(base()
                .empNo("PF-ONLY").days(days).esiEligible(false).build());

        assertTrue(r.getPfEmployee().signum() > 0);
        assertEquals(0, r.getEsiEmployee().signum());
        assertEquals(0, r.getEsiEmployer().signum());
        assertTrue(r.getNotes().stream().anyMatch(n -> n.contains("not ESI-eligible")),
                "a zero deduction must always explain itself");
    }

    @Test
    @DisplayName("ESI-eligible but not PF-eligible: employer PF cost is zero too")
    void esiOnly() {
        AttendanceDays days = AttendanceDays.reconcile(bd("27"), bd("4"), bd("0"), bd("0"), bd("0"), 31);
        SalaryComputationResult r = SalaryFormula.compute(base()
                .empNo("ESI-ONLY").days(days).pfEligible(false).build());

        assertEquals(0, r.getPfEmployee().signum());
        assertEquals(0, r.getPfEps().signum());
        assertEquals(0, r.getPfEpf().signum());
        assertEquals(0, r.getPfEmployerCost().signum());
        assertTrue(r.getEsiEmployee().signum() > 0);
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  Attendance boundaries
    // ═════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("a fully absent month earns nothing and deducts no statutory amounts")
    void fullyAbsentMonth() {
        AttendanceDays days = AttendanceDays.reconcile(bd("0"), bd("0"), bd("0"), bd("0"), bd("0"), 31);
        SalaryComputationResult r = SalaryFormula.compute(base()
                .empNo("ABSENT").days(days).otherDeductionTotal(bd("0")).build());

        assertEquals(0, r.getDays().absent().compareTo(bd("31")), "all 31 days derived as absent");
        assertEquals(0, r.getGrossEarned().signum());
        assertEquals(0, r.getPfEmployee().signum());
        assertEquals(0, r.getEsiEmployee().signum());
        assertEquals(0, r.getNetPay().signum());
    }

    @Test
    @DisplayName("half-days contribute 0.5 to the paid weight")
    void halfDays() {
        // 24 full + 1 half = 24.5 worked, week-off 4  ->  P = 28.5
        AttendanceDays days = AttendanceDays.reconcile(bd("24.5"), bd("4"), bd("0"), bd("0"), bd("0"), 31);
        SalaryComputationResult r = SalaryFormula.compute(base().empNo("HALF").days(days).build());

        assertEquals(0, r.getPaidWeight().compareTo(bd("28.5")));
        assertEquals(0, r.getDays().absent().compareTo(bd("2.5")));
    }

    @Test
    @DisplayName("a mid-month joiner is a normal case, not an error — paid for the days on the rolls out of the WHOLE month")
    void midMonthJoiner() {
        // Joined on the 25th of a 31-day month: 7 calendar days on the rolls, 6 worked + 1 week-off.
        AttendanceDays days = AttendanceDays.reconcile(bd("6"), bd("1"), bd("0"), bd("0"), bd("0"), 7, 31);
        SalaryComputationResult r = SalaryFormula.compute(base().empNo("JOINER").days(days).build());

        assertEquals(31, r.getDenominatorDays(), "D is the length of the pay month, not the active window");
        assertEquals(0, r.getPaidWeight().compareTo(bd("7")));
        assertEquals("4516.13", r.grossForDisplay().toPlainString(), "20,000 x 7/31");
        assertEquals(0, r.getDays().absent().compareTo(BigDecimal.ZERO),
                "absence is still derived from the window, so a joiner has no absent days before joining");
    }

    @Test
    @DisplayName("joined 22 Sep (9 days on the rolls of a 30-day month), 8 worked + 1 week-off, earns 9/30")
    void septemberJoinerEarnsNineThirtieths() {
        AttendanceDays days = AttendanceDays.reconcile(bd("8"), bd("1"), bd("0"), bd("0"), bd("0"), 9, 30);
        SalaryComputationResult r = SalaryFormula.compute(base().empNo("13341").days(days).build());

        assertEquals(30, r.getDenominatorDays());
        assertEquals(0, r.getProrationFactor().compareTo(bd("0.3")));
        assertEquals("6000.00", r.grossForDisplay().toPlainString(), "20,000 x 9/30");
    }

    @Test
    @DisplayName("buckets that exceed the calendar are rejected — a data fault must never become a pay decision")
    void reconciliationGuard() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                AttendanceDays.reconcile(bd("25"), bd("5"), bd("3"), bd("0"), bd("2"), 31));
        assertTrue(ex.getMessage().contains("do not reconcile"));
        assertTrue(ex.getMessage().contains("refusing to compute"),
                "the message must say what it refused to do and why");
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  Invariants — must hold for every input
    // ═════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("invariant: the earned components always sum to the gross")
    void invariantComponentsSumToGross() {
        for (String worked : List.of("0", "10", "18.5", "25", "27")) {
            AttendanceDays days = AttendanceDays.reconcile(bd(worked), bd("4"), bd("0"), bd("0"), bd("0"), 31);
            SalaryComputationResult r = SalaryFormula.compute(base().empNo("INV-" + worked).days(days).build());
            BigDecimal sum = r.getEarnedComponents().stream()
                    .map(EarnedComponent::earnedAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            assertEquals(0, sum.compareTo(r.getGrossEarned()), "worked=" + worked);
        }
    }

    @Test
    @DisplayName("invariant: EPF + EPS always equals the 12% actually remitted")
    void invariantEmployerPfSplit() {
        for (String basic : List.of("1000", "7000", "12000", "20000", "50000")) {
            AttendanceDays days = AttendanceDays.reconcile(bd("25"), bd("4"), bd("0"), bd("0"), bd("0"), 31);
            SalaryComputationResult r = SalaryFormula.compute(base()
                    .empNo("SPLIT-" + basic)
                    .components(components(basic, "0", "0", "0", "0"))
                    .days(days).build());
            assertEquals(0, r.getPfEps().add(r.getPfEpf()).compareTo(r.getPfEmployerTotal12()),
                    "basic=" + basic);
        }
    }

    @Test
    @DisplayName("invariant: WA is in the gross but in neither statutory base")
    void invariantWashingAllowanceExcluded() {
        AttendanceDays days = AttendanceDays.reconcile(bd("27"), bd("4"), bd("0"), bd("0"), bd("0"), 31);
        SalaryComputationResult withWa    = SalaryFormula.compute(base().empNo("WA-Y").days(days).build());
        SalaryComputationResult withoutWa = SalaryFormula.compute(base().empNo("WA-N").days(days)
                .components(components("7000", "6000", "5000", "0", "1000")).build());

        assertTrue(withWa.getGrossEarned().compareTo(withoutWa.getGrossEarned()) > 0,
                "WA raises the gross");
        assertEquals(0, withWa.getPfBase().compareTo(withoutWa.getPfBase()),
                "WA must not touch the PF base");
        assertEquals(0, withWa.getEsiBase().compareTo(withoutWa.getEsiBase()),
                "WA must not touch the ESI base");
    }

    @Test
    @DisplayName("invariant: overtime has no representation at all — it cannot reach the gross or the ESI base")
    void invariantNoOvertime() {
        // There is deliberately no overtime field on SalaryComputationInput. This test documents
        // that as an intentional design decision rather than an omission: overtime is a separate
        // manual cash flow and the engine must never pay it.
        long overtimeFields = java.util.Arrays.stream(SalaryComputationInput.class.getDeclaredFields())
                .filter(f -> f.getName().toLowerCase().contains("overtime"))
                .count();
        assertEquals(0, overtimeFields,
                "overtime is out of payroll scope — it must not be an input to the formula");
    }

    @Test
    @DisplayName("negative net pay is computed and flagged, never silently clamped to zero")
    void negativeNetIsFlagged() {
        AttendanceDays days = AttendanceDays.reconcile(bd("5"), bd("1"), bd("0"), bd("0"), bd("0"), 31);
        SalaryComputationResult r = SalaryFormula.compute(base()
                .empNo("NEG").days(days).otherDeductionTotal(bd("50000")).build());

        assertTrue(r.getNetPay().signum() < 0, "the real figure must survive, so it can be reviewed");
        assertTrue(r.getNotes().stream().anyMatch(n -> n.contains("NEGATIVE")));
    }

    @Test
    @DisplayName("WEEKLY is computed accurately using weekly divisor, not falling back to MONTHLY")
    void weeklyIsComputedWithDivisor() {
        AttendanceDays days = AttendanceDays.reconcile(bd("24"), bd("4"), bd("0"), bd("0"), bd("0"), 31);
        SalaryComputationResult r = SalaryFormula.compute(base()
                .empNo("WK")
                .salaryType(SalaryType.WEEKLY)
                .calculationType(CalculationType.DAYS_7)
                .days(days)
                .build());
        assertNotNull(r);
        assertEquals(SalaryType.WEEKLY, r.getSalaryType());
        assertEquals(7, r.getDenominatorDays());
        assertTrue(r.getGrossEarned().signum() > 0);
    }

    @Test
    @DisplayName("missing salary components are rejected, not treated as a zero salary")
    void missingComponentsRejected() {
        AttendanceDays days = AttendanceDays.reconcile(bd("25"), bd("4"), bd("0"), bd("0"), bd("0"), 31);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                SalaryFormula.compute(base().empNo("NOCOMP").components(List.of()).days(days).build()));
        assertTrue(ex.getMessage().contains("No salary components"));
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  Food Deduction & Attendance Reward tests
    // ═════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("food deduction increases total deductions and reduces net pay without altering statutory bases")
    void foodDeductionIncreasesDeductionsAndReducesNet() {
        AttendanceDays days = AttendanceDays.reconcile(bd("25"), bd("4"), bd("0"), bd("0"), bd("0"), 31);
        
        // Compute baseline without food deduction
        SalaryComputationResult baseline = SalaryFormula.compute(base().empNo("BASE").days(days).build());

        // Compute with food deduction of 1000
        BigDecimal foodAmount = bd("1000.00");
        SalaryComputationResult withFood = SalaryFormula.compute(base()
                .empNo("FOOD")
                .days(days)
                .foodDeduction(foodAmount)
                .build());

        // Assertions
        assertEquals(0, foodAmount.compareTo(withFood.getFoodDeduction()));
        assertEquals(0, baseline.getTotalDeductions().add(foodAmount).compareTo(withFood.getTotalDeductions()),
                "total deductions must include food deduction");
        assertEquals(0, baseline.getNetPay().subtract(foodAmount).compareTo(withFood.getNetPay()),
                "net pay must decrease by food deduction amount");
        assertEquals(0, baseline.getPfBase().compareTo(withFood.getPfBase()),
                "PF base must remain untouched by food deduction");
        assertEquals(0, baseline.getEsiBase().compareTo(withFood.getEsiBase()),
                "ESI base must remain untouched by food deduction");
    }

    @Test
    @DisplayName("attendance reward increases earnings and net pay without entering ESI or PF bases")
    void attendanceRewardIncreasesEarningsWithoutAlteringEsiOrPfBase() {
        AttendanceDays days = AttendanceDays.reconcile(bd("25"), bd("4"), bd("0"), bd("0"), bd("0"), 31);
        
        // Compute baseline without reward
        SalaryComputationResult baseline = SalaryFormula.compute(base().empNo("BASE").days(days).build());

        // Compute with attendance reward of 1500
        BigDecimal rewardAmount = bd("1500.00");
        SalaryComputationResult withReward = SalaryFormula.compute(base()
                .empNo("REWARD")
                .days(days)
                .attendanceReward(rewardAmount)
                .build());

        // Assertions
        assertEquals(0, rewardAmount.compareTo(withReward.getAttendanceReward()));
        assertEquals(0, baseline.getTotalEarnings().add(rewardAmount).compareTo(withReward.getTotalEarnings()),
                "total earnings must include attendance reward");
        assertEquals(0, baseline.getNetPay().add(rewardAmount).compareTo(withReward.getNetPay()),
                "net pay must increase by attendance reward amount");
        assertEquals(0, baseline.getPfBase().compareTo(withReward.getPfBase()),
                "PF base must NOT include attendance reward");
        assertEquals(0, baseline.getEsiBase().compareTo(withReward.getEsiBase()),
                "ESI base must NOT include attendance reward (kept as separate last step)");
        assertEquals(0, baseline.getPfEmployee().compareTo(withReward.getPfEmployee()),
                "employee PF must not change");
        assertEquals(0, baseline.getEsiEmployee().compareTo(withReward.getEsiEmployee()),
                "employee ESI must not change");
    }

    @Test
    @DisplayName("combined food deduction and attendance reward are tracked distinctly in result")
    void combinedFoodDeductionAndAttendanceReward() {
        AttendanceDays days = AttendanceDays.reconcile(bd("25"), bd("4"), bd("0"), bd("0"), bd("0"), 31);
        
        SalaryComputationResult baseline = SalaryFormula.compute(base().empNo("BASE").days(days).build());

        BigDecimal foodAmount = bd("750.00");
        BigDecimal rewardAmount = bd("2000.00");

        SalaryComputationResult combined = SalaryFormula.compute(base()
                .empNo("COMBINED")
                .days(days)
                .foodDeduction(foodAmount)
                .attendanceReward(rewardAmount)
                .build());

        assertEquals(0, foodAmount.compareTo(combined.getFoodDeduction()));
        assertEquals(0, rewardAmount.compareTo(combined.getAttendanceReward()));
        assertEquals(0, baseline.getTotalEarnings().add(rewardAmount).compareTo(combined.getTotalEarnings()));
        assertEquals(0, baseline.getTotalDeductions().add(foodAmount).compareTo(combined.getTotalDeductions()));
        assertEquals(0, baseline.getNetPay().add(rewardAmount).subtract(foodAmount).compareTo(combined.getNetPay()));
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  Recovery capping — which deductions may be reduced, and which may not
    // ═════════════════════════════════════════════════════════════════════════

    @Test
    @DisplayName("food and travel recoveries are capped so they can never drive net pay negative")
    void recoveriesAreCappedAtAvailableEarnings() {
        AttendanceDays days = AttendanceDays.reconcile(bd("5"), bd("1"), bd("0"), bd("0"), bd("0"), 31);

        // Recoveries far larger than anything the employee earned this month.
        SalaryComputationResult r = SalaryFormula.compute(base()
                .empNo("CAP")
                .days(days)
                .foodDeduction(bd("40000"))
                .travelDeduction(bd("40000"))
                .build());

        assertTrue(r.getNetPay().signum() >= 0,
                "employer-side recoveries must never push net pay below zero");
        assertTrue(r.getFoodDeduction().compareTo(bd("40000")) < 0,
                "the applied food deduction must be the capped amount, not the requested one");
        assertTrue(r.getCarriedForwardRecovery().signum() > 0,
                "the unrecovered balance must be surfaced, not silently dropped");
        assertTrue(r.getNotes().stream().anyMatch(n -> n.contains("Carried forward")),
                "capping must be explained on the payslip notes");
    }

    @Test
    @DisplayName("otherDeductionTotal is NOT capped — loan EMIs and attachments must stay visible as negative net")
    void contractualDeductionsAreNotCapped() {
        // otherDeductionTotal carries loan EMIs, advances and court attachments. Those ledgers
        // book a full instalment regardless, so silently under-deducting here would desynchronise
        // payroll from them. An over-deduction must remain visible for a human to resolve.
        AttendanceDays days = AttendanceDays.reconcile(bd("5"), bd("1"), bd("0"), bd("0"), bd("0"), 31);

        SalaryComputationResult r = SalaryFormula.compute(base()
                .empNo("LOAN").days(days).otherDeductionTotal(bd("50000")).build());

        assertTrue(r.getNetPay().signum() < 0, "the real figure must survive, so it can be reviewed");
        assertTrue(r.getNotes().stream().anyMatch(n -> n.contains("NEGATIVE")));
        assertEquals(0, bd("50000").compareTo(r.getOtherDeductionTotal()),
                "the full contractual deduction must be reported, not a capped one");
        assertEquals(0, BigDecimal.ZERO.compareTo(r.getCarriedForwardRecovery()),
                "contractual deductions never carry forward — only recoveries do");
    }
}
