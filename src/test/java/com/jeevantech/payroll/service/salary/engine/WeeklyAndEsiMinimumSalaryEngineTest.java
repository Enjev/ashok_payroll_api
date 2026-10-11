package com.jeevantech.payroll.service.salary.engine;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Salary Engine — Weekly, Daily, Monthly Proration, ESI Minimum Limit & Statutory Verification")
class WeeklyAndEsiMinimumSalaryEngineTest {

    private static final BenefitNormsSnapshot PF_NORMS = new BenefitNormsSnapshot(
            "PF", BigDecimal.ZERO, new BigDecimal("15000"),
            new BigDecimal("12"), new BigDecimal("3.67"), new BigDecimal("8.33"),
            new BigDecimal("0.5"), new BigDecimal("0.5"), BigDecimal.ZERO,
            LocalDate.of(2020, 8, 1));

    private static final BenefitNormsSnapshot ESI_NORMS = new BenefitNormsSnapshot(
            "ESI", new BigDecimal("2600"), new BigDecimal("21000"),
            new BigDecimal("0.75"), new BigDecimal("3.25"), BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            LocalDate.of(2019, 7, 1));

    private static List<PayComponent> monthlyComponents(String totalSalary) {
        BigDecimal total = new BigDecimal(totalSalary);
        // 40% Basic, 30% DA, 20% HRA, 10% WA
        return List.of(
                PayComponent.of("BASIC", total.multiply(new BigDecimal("0.40")).toString(), true, true),
                PayComponent.of("DA",    total.multiply(new BigDecimal("0.30")).toString(), true, true),
                PayComponent.of("HRA",   total.multiply(new BigDecimal("0.20")).toString(), false, true),
                PayComponent.of("WA",    total.multiply(new BigDecimal("0.10")).toString(), false, false)
        );
    }

    private static List<PayComponent> dailyComponents(String dailyRate) {
        BigDecimal rate = new BigDecimal(dailyRate);
        return List.of(
                PayComponent.of("BASIC", rate.multiply(new BigDecimal("0.50")).toString(), true, true),
                PayComponent.of("DA",    rate.multiply(new BigDecimal("0.30")).toString(), true, true),
                PayComponent.of("HRA",   rate.multiply(new BigDecimal("0.20")).toString(), false, true)
        );
    }

    private static List<PayComponent> weeklyComponents(String weeklySalary) {
        BigDecimal weekly = new BigDecimal(weeklySalary);
        return List.of(
                PayComponent.of("BASIC", weekly.multiply(new BigDecimal("0.50")).toString(), true, true),
                PayComponent.of("DA",    weekly.multiply(new BigDecimal("0.30")).toString(), true, true),
                PayComponent.of("HRA",   weekly.multiply(new BigDecimal("0.20")).toString(), false, true)
        );
    }

    private static BigDecimal bd(String s) { return new BigDecimal(s); }

    // ─────────────────────────────────────────────────────────────────────────
    // 1. DAILY WAGE CALCULATION
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    @DisplayName("Daily Worker: 15 worked days @ ₹400/day = ₹6,000 exactly")
    void testDailyWorkerWorkedOnly() {
        AttendanceDays days = AttendanceDays.reconcile(
                bd("15"), bd("0"), bd("0"), bd("0"), bd("0"), 31);

        SalaryComputationResult res = SalaryFormula.compute(SalaryComputationInput.builder()
                .empNo("D001")
                .salaryType(SalaryType.DAILY)
                .calculationType(CalculationType.ACTUAL_MONTH_DAYS) // Irrelevant for DAILY
                .components(dailyComponents("400"))
                .days(days)
                .pfEligible(true)
                .esiEligible(true)
                .pfNorms(PF_NORMS)
                .esiNorms(ESI_NORMS)
                .build());

        assertEquals(new BigDecimal("6000.00"), RoundingPolicy.money(res.getGrossEarned()));
        assertEquals(0, res.getDenominatorDays());
        // PF Base = Basic (200*15=3000) + DA (120*15=1800) = 4800
        assertEquals(new BigDecimal("4800.00"), RoundingPolicy.money(res.getPfBase()));
        assertEquals(new BigDecimal("576"), res.getPfEmployee()); // 12% of 4800 = 576
        // ESI Base = Basic(3000) + DA(1800) + HRA(1200) = 6000 >= 2600 min limit
        assertEquals(new BigDecimal("6000.00"), RoundingPolicy.money(res.getEsiBase()));
        assertEquals(new BigDecimal("45"), res.getEsiEmployee()); // 6000 * 0.75% = 45
    }

    @Test
    @DisplayName("Daily Worker: 15 worked + 1 festival holiday + 1 paid leave @ ₹400 = 17 days * 400 = ₹6,800")
    void testDailyWorkerWithPaidLeaveAndHoliday() {
        AttendanceDays days = AttendanceDays.reconcile(
                bd("15"), // worked
                bd("0"),  // week-off (unpaid for daily)
                bd("1"),  // festival holiday
                bd("0"),  // holiday worked
                bd("1"),  // paid leave
                31);

        SalaryComputationResult res = SalaryFormula.compute(SalaryComputationInput.builder()
                .empNo("D002")
                .salaryType(SalaryType.DAILY)
                .components(dailyComponents("400"))
                .days(days)
                .pfEligible(true)
                .esiEligible(true)
                .pfNorms(PF_NORMS)
                .esiNorms(ESI_NORMS)
                .build());

        assertEquals(0, bd("17").compareTo(res.getPaidWeight()));
        assertEquals(new BigDecimal("6800.00"), RoundingPolicy.money(res.getGrossEarned()));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 2. WEEKLY SALARY PRORATION (DAYS_7, DAYS_6, DAYS_5)
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    @DisplayName("Weekly: DAYS_7 setting (Standard 7-day week, rest days paid) - rate ₹3500/week, 28 paid days = ₹14,000")
    void testWeeklySalaryDays7() {
        AttendanceDays days = AttendanceDays.reconcile(
                bd("24"), bd("4"), bd("0"), bd("0"), bd("0"), 31);

        SalaryComputationResult res = SalaryFormula.compute(SalaryComputationInput.builder()
                .empNo("W001")
                .salaryType(SalaryType.WEEKLY)
                .calculationType(CalculationType.DAYS_7)
                .components(weeklyComponents("3500"))
                .days(days)
                .pfEligible(true)
                .esiEligible(true)
                .pfNorms(PF_NORMS)
                .esiNorms(ESI_NORMS)
                .build());

        assertEquals(7, res.getDenominatorDays());
        assertEquals(0, bd("28").compareTo(res.getPaidWeight())); // 24 worked + 4 week off
        // Factor = 28 / 7 = 4.0
        // Gross = 3500 * 4.0 = 14,000
        assertEquals(new BigDecimal("14000.00"), RoundingPolicy.money(res.getGrossEarned()));
    }

    @Test
    @DisplayName("Weekly: DAYS_6 setting (6-day week, rest days unpaid) - rate ₹3500/week, 24 worked days = ₹14,000")
    void testWeeklySalaryDays6() {
        AttendanceDays days = AttendanceDays.reconcile(
                bd("24"), bd("4"), bd("0"), bd("0"), bd("0"), 31);

        SalaryComputationResult res = SalaryFormula.compute(SalaryComputationInput.builder()
                .empNo("W002")
                .salaryType(SalaryType.WEEKLY)
                .calculationType(CalculationType.DAYS_6)
                .components(weeklyComponents("3500"))
                .days(days)
                .pfEligible(true)
                .esiEligible(true)
                .pfNorms(PF_NORMS)
                .esiNorms(ESI_NORMS)
                .build());

        assertEquals(6, res.getDenominatorDays());
        assertEquals(0, bd("24").compareTo(res.getPaidWeight())); // rest day unpaid
        // Factor = 24 / 6 = 4.0
        // Gross = 3500 * 4.0 = 14,000
        assertEquals(new BigDecimal("14000.00"), RoundingPolicy.money(res.getGrossEarned()));
    }

    @Test
    @DisplayName("Weekly: DAYS_5 setting (5-day week, 2 rest days unpaid) - rate ₹3500/week, 20 worked days = ₹14,000")
    void testWeeklySalaryDays5() {
        AttendanceDays days = AttendanceDays.reconcile(
                bd("20"), bd("8"), bd("0"), bd("0"), bd("0"), 31);

        SalaryComputationResult res = SalaryFormula.compute(SalaryComputationInput.builder()
                .empNo("W003")
                .salaryType(SalaryType.WEEKLY)
                .calculationType(CalculationType.DAYS_5)
                .components(weeklyComponents("3500"))
                .days(days)
                .pfEligible(true)
                .esiEligible(true)
                .pfNorms(PF_NORMS)
                .esiNorms(ESI_NORMS)
                .build());

        assertEquals(5, res.getDenominatorDays());
        assertEquals(0, bd("20").compareTo(res.getPaidWeight())); // rest days unpaid
        // Factor = 20 / 5 = 4.0
        // Gross = 3500 * 4.0 = 14,000
        assertEquals(new BigDecimal("14000.00"), RoundingPolicy.money(res.getGrossEarned()));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 3. MONTHLY SALARY DENOMINATOR OPTIONS (26, 30, ACTUAL)
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    @DisplayName("Monthly: FIXED_26_DAYS - Salary ₹26,000, 13 paid days = ₹13,000")
    void testMonthlyFixed26Days() {
        AttendanceDays days = AttendanceDays.reconcile(
                bd("13"), bd("0"), bd("0"), bd("0"), bd("0"), 31);

        SalaryComputationResult res = SalaryFormula.compute(SalaryComputationInput.builder()
                .empNo("M001")
                .salaryType(SalaryType.MONTHLY)
                .calculationType(CalculationType.FIXED_26_DAYS)
                .components(monthlyComponents("26000"))
                .days(days)
                .pfEligible(true)
                .esiEligible(true)
                .pfNorms(PF_NORMS)
                .esiNorms(ESI_NORMS)
                .build());

        assertEquals(26, res.getDenominatorDays());
        // 26,000 / 26 * 13 = 13,000.00
        assertEquals(new BigDecimal("13000.00"), RoundingPolicy.money(res.getGrossEarned()));
    }

    @Test
    @DisplayName("Monthly: FIXED_30_DAYS - Salary ₹30,000, 15 paid days = ₹15,000")
    void testMonthlyFixed30Days() {
        AttendanceDays days = AttendanceDays.reconcile(
                bd("15"), bd("0"), bd("0"), bd("0"), bd("0"), 31);

        SalaryComputationResult res = SalaryFormula.compute(SalaryComputationInput.builder()
                .empNo("M002")
                .salaryType(SalaryType.MONTHLY)
                .calculationType(CalculationType.FIXED_30_DAYS)
                .components(monthlyComponents("30000"))
                .days(days)
                .pfEligible(true)
                .esiEligible(true)
                .pfNorms(PF_NORMS)
                .esiNorms(ESI_NORMS)
                .build());

        assertEquals(30, res.getDenominatorDays());
        // 30,000 / 30 * 15 = 15,000.00
        assertEquals(new BigDecimal("15000.00"), RoundingPolicy.money(res.getGrossEarned()));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 4. ESI MINIMUM LIMIT (Option B) & CEILING VERIFICATION
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    @DisplayName("ESI Minimum Limit: Base ₹2,400 < ₹2,600 floor -> employer bears both shares (employee ₹0, employer 4%)")
    void testEsiBelowMinimumFloorExempt() {
        // Daily rate ₹400, worked 6 days -> Gross ₹2400, ESI Base = ₹2400
        AttendanceDays days = AttendanceDays.reconcile(
                bd("6"), bd("0"), bd("0"), bd("0"), bd("0"), 31);

        SalaryComputationResult res = SalaryFormula.compute(SalaryComputationInput.builder()
                .empNo("ESI001")
                .salaryType(SalaryType.DAILY)
                .components(dailyComponents("400"))
                .days(days)
                .pfEligible(true)
                .esiEligible(true)
                .pfNorms(PF_NORMS)
                .esiNorms(ESI_NORMS) // min limit = 2600
                .build());

        assertEquals(new BigDecimal("2400.00"), RoundingPolicy.money(res.getEsiBase()));
        assertEquals(BigDecimal.ZERO, res.getEsiEmployee(), "Employee ESI must be 0 below ₹2,600");
        // The employer bears both shares: (0.75% + 3.25%) of 2,400 = 96
        assertEquals(new BigDecimal("96"), res.getEsiEmployer(), "Employer ESI must be 4% below ₹2,600");
        assertTrue(res.getNotes().stream().anyMatch(n -> n.contains("below statutory minimum limit 2600")));
    }

    @Test
    @DisplayName("ESI At Minimum Limit: Base ₹2,600 == ₹2,600 floor -> Normal ESI applies (0.75% = ₹20)")
    void testEsiAtMinimumFloorApplies() {
        // Daily rate ₹100 (BASIC 60 + DA 40), worked 26 days -> ESI base exactly ₹2,600. The rate is
        // kept small on purpose: contracted pay x 26 must stay under the ₹21,000 ceiling, or the
        // employee is outside ESI altogether.
        List<PayComponent> comps = List.of(
                PayComponent.of("BASIC", "60", true, true),
                PayComponent.of("DA", "40", true, true)
        );
        AttendanceDays days = AttendanceDays.reconcile(
                bd("26"), bd("0"), bd("0"), bd("0"), bd("0"), 31);

        SalaryComputationResult res = SalaryFormula.compute(SalaryComputationInput.builder()
                .empNo("ESI002")
                .salaryType(SalaryType.DAILY)
                .components(comps)
                .days(days)
                .pfEligible(true)
                .esiEligible(true)
                .pfNorms(PF_NORMS)
                .esiNorms(ESI_NORMS)
                .build());

        assertEquals(new BigDecimal("2600.00"), RoundingPolicy.money(res.getEsiBase()));
        // 2600 * 0.75% = 19.5 -> CEILING rounds to 20
        assertEquals(new BigDecimal("20"), res.getEsiEmployee());
        // 2600 * 3.25% = 84.5 -> CEILING rounds to 85
        assertEquals(new BigDecimal("85"), res.getEsiEmployer());
    }

    @Test
    @DisplayName("ESI Ceiling: full-month ESI pay ₹25,200 is above ₹21,000 -> no ESI for employee or employer")
    void testEsiCeilingApplied() {
        AttendanceDays days = AttendanceDays.reconcile(
                bd("31"), bd("0"), bd("0"), bd("0"), bd("0"), 31);

        SalaryComputationResult res = SalaryFormula.compute(SalaryComputationInput.builder()
                .empNo("ESI003")
                .salaryType(SalaryType.MONTHLY)
                .calculationType(CalculationType.ACTUAL_MONTH_DAYS)
                .components(monthlyComponents("28000")) // ESI base = Basic(11200) + DA(8400) + HRA(5600) = 25200
                .days(days)
                .pfEligible(true)
                .esiEligible(true)
                .pfNorms(PF_NORMS)
                .esiNorms(ESI_NORMS) // ceiling = 21000
                .build());

        assertEquals(0, res.getEsiEmployee().signum());
        assertEquals(0, res.getEsiEmployer().signum());
        assertEquals(0, res.getEsiBase().signum());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 5. ALLOWANCES & DEDUCTIONS WIRING
    // ─────────────────────────────────────────────────────────────────────────
    @Test
    @DisplayName("Allowances and Deductions: Incentive added, deductions subtracted correctly")
    void testAllowancesAndDeductions() {
        AttendanceDays days = AttendanceDays.reconcile(
                bd("26"), bd("4"), bd("0"), bd("0"), bd("0"), 30);

        SalaryComputationResult res = SalaryFormula.compute(SalaryComputationInput.builder()
                .empNo("AD001")
                .salaryType(SalaryType.MONTHLY)
                .calculationType(CalculationType.FIXED_30_DAYS)
                .components(monthlyComponents("30000"))
                .days(days)
                .pfEligible(true)
                .esiEligible(true)
                .incentiveTotal(new BigDecimal("1500")) // Allowance / incentive
                .attendanceReward(new BigDecimal("500"))
                .foodDeduction(new BigDecimal("300"))
                .travelDeduction(new BigDecimal("200"))
                .otherDeductionTotal(new BigDecimal("2000")) // e.g. Salary Advance
                .pfNorms(PF_NORMS)
                .esiNorms(ESI_NORMS)
                .build());

        // Gross Earned = 30,000 (full month)
        // Total Earnings = 30,000 + 1,500 + 500 = 32,000
        assertEquals(new BigDecimal("30000.00"), RoundingPolicy.money(res.getGrossEarned()));
        assertEquals(new BigDecimal("32000.00"), RoundingPolicy.money(res.getTotalEarnings()));

        // Statutory: PF capped at 15000 -> 1800. ESI: ESI-flagged pay is above 21000, so none. Statutory = 1800
        // Other Deductions: 2000 (Advance) + 300 (Food) + 200 (Travel) = 2500
        // Total Deductions = 1800 + 2500 = 4300
        // Net Pay = 32000 - 4300 = 27700
        assertEquals(new BigDecimal("4300.00"), RoundingPolicy.money(res.getTotalDeductions()));
        assertEquals(new BigDecimal("27700.00"), RoundingPolicy.money(res.getNetPay()));
    }
}
