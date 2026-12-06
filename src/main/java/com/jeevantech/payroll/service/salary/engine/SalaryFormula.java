package com.jeevantech.payroll.service.salary.engine;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * <h1>The salary formula — the single place the arithmetic lives</h1>
 *
 * <p>Pure, static, deterministic. No I/O, no clock, no Spring, no JPA. Give it a
 * {@link SalaryComputationInput}, get a {@link SalaryComputationResult} carrying every intermediate.
 * The same input always yields the same output, which is what makes the business team's spreadsheet
 * usable as a regression test.</p>
 *
 * <p>Read {@code package-info.java} in this package first — it contains the full eleven-step formula
 * with worked examples. This class is that document expressed as code, in the same order, with the
 * step numbers in the comments so the two can be checked against each other.</p>
 *
 * <h2>The golden examples this must reproduce exactly</h2>
 * <pre>
 *   STAFF / MONTHLY  20,000  worked 25, week-off 4, absent 2, incentive 1,650, deduction 1,800
 *     gross 18,709.68 · PF base 12,161.29 · ESI base 19,424.19
 *     PF 1,459 / EPS 1,013 / EPF 446 · ESI 146 / employer 632 · NET 16,955
 *
 *   WORKER / DAILY    500/day  worked 25, incentive 1,000, deduction 1,800
 *     gross 12,500.00 · PF base 8,125.00 · ESI base 12,875.00
 *     PF 975 / EPS 677 / EPF 298 · ESI 97 / employer 419 · NET 10,628
 * </pre>
 *
 * @see SalaryComputationInput
 * @see SalaryComputationResult
 * @see StatutoryCalculator
 */
// ====================================================================================================
// CRITICAL NOTICE TO DEVELOPERS:
// The Salary Engine arithmetic and formulas are built properly, fully verified, and working fine as expected.
// Do NOT modify or refactor existing calculation logic unless there is an approved new requirement.
// Before making ANY changes to this engine, you MUST check with and get approval from:
// SDE-1 Developer: Ebi Samuel (ebi.dev26@gmail.com and ebi@jeevantech.in)
// ====================================================================================================
public final class SalaryFormula {

    private SalaryFormula() { }

    private static final BigDecimal ONE = BigDecimal.ONE;

    /**
     * Compute one employee's salary for one pay period.
     *
     * @throws IllegalArgumentException if the input is structurally invalid — no salary type, no day
     *         buckets, or day buckets that do not reconcile to the calendar. These are data faults
     *         and must surface as errors, never as a quietly wrong payslip.
     */
    public static SalaryComputationResult compute(SalaryComputationInput in) {
        validate(in);

        final SalaryType      salaryType      = in.getSalaryType();
        final CalculationType calculationType = in.getCalculationType();
        final AttendanceDays  days            = in.getDays();
        final List<String>    notes           = new ArrayList<>();

        // ── STEPS 2 & 4 — denominator, paid weight, proration factor ─────────
        // The strategy encapsulates the MONTHLY-vs-DAILY difference. Note that `factor` means two
        // different things: a ratio (P/D) for MONTHLY, a day count (P) for DAILY.
        final ProrationStrategy strategy = ProrationStrategy.forType(salaryType);
        final int        denominatorDays = strategy.denominatorDays(days, calculationType);
        final BigDecimal paidWeight      = strategy.paidWeight(days, calculationType, in.getHolidayMultiplier());
        final BigDecimal factor          = strategy.factor(days, calculationType, in.getHolidayMultiplier());

        // A factor above 1.0 is legitimate: it means holiday-work premiums outweighed unpaid days.
        // Surfaced as a note rather than clamped, because clamping would delete the 2x entitlement.
        if (salaryType == SalaryType.MONTHLY && factor.compareTo(ONE) > 0) {
            notes.add("Proration factor " + factor + " exceeds 1.0 because "
                    + days.holidayWorked() + " holiday day(s) were worked at double wages.");
        }
        if (days.absent().signum() > 0) {
            notes.add(days.absent() + " day(s) unpaid (absent / LOP).");
        }

        // ── STEP 5 — prorate each component individually, full precision ─────
        final List<EarnedComponent> earned = strategy.proratedComponents(in.getComponents(), days, calculationType, in.getHolidayMultiplier());
        final BigDecimal grossEarned = earned.stream()
                .map(EarnedComponent::earnedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        // ── STEP 6 — statutory bases from FLAGGED components, then flat caps ──
        final BigDecimal pfBaseUncapped  = StatutoryCalculator.pfBaseUncapped(earned);
        // PF as a single outcome: a norms change effective mid-month is split by calendar days.
        // Only the days the employee is covered by PF count: base x eligibleDays / periodDays, then the ceiling.
        final BigDecimal pfContributory = EligibilityWindow.scale(
                pfBaseUncapped, in.getPfEligibleDays(), in.getPfPeriodDays());
        final boolean pfCovered = in.isPfEligible() && (in.getPfEligibleDays() == null || in.getPfEligibleDays() > 0);
        final StatutoryCalculator.PfOutcome pfOutcome = StatutoryCalculator.pf(
                pfContributory, in.getPfNorms(), in.getPfNormsNext(), in.getPfNextWeight(), pfCovered,
                in.isPfEpsExempt());
        final BigDecimal pfBase          = pfOutcome.getBase();
        final boolean    pfCapApplied    = pfOutcome.isCapApplied();

        final BigDecimal esiBaseUncapped = StatutoryCalculator.esiBaseUncapped(
                earned, in.getIncentiveTotal(), in.isIncentiveEsiApplicable());
        // ESI as a single outcome: a norms change effective mid-month is split by calendar days.
        final BigDecimal esiContributory = EligibilityWindow.scale(
                esiBaseUncapped, in.getEsiEligibleDays(), in.getEsiPeriodDays());
        final boolean esiCovered = in.isEsiEligible() && (in.getEsiEligibleDays() == null || in.getEsiEligibleDays() > 0);
        // Above the ESI ceiling the employee is outside ESI. The test is on FULL-MONTH contracted pay
        // (daily rate x 26 for a daily worker), never on attendance-reduced earnings.
        final BigDecimal esiContractedMonthly = esiContractedMonthlyBase(in, salaryType);
        final StatutoryCalculator.EsiOutcome esiOutcome = StatutoryCalculator.esi(
                esiContributory, esiContractedMonthly,
                in.getEsiNorms(), in.getEsiNormsNext(), in.getEsiNextWeight(), esiCovered);
        final BigDecimal esiBase         = esiOutcome.getBase();
        final boolean    esiCapApplied   = esiOutcome.isCapApplied();

        if (pfOutcome.isSplit()) {
            notes.add("PF norms changed on " + in.getPfNormsNext().effectiveFrom() + ": the days before it use "
                    + "ceiling " + in.getPfNorms().ceilingLimit() + " at " + in.getPfNorms().employeeContribution()
                    + "%, the days from it use ceiling " + in.getPfNormsNext().ceilingLimit() + " at "
                    + in.getPfNormsNext().employeeContribution() + "% (" + RoundingPolicy.money(
                    BigDecimal.ONE.subtract(in.getPfNextWeight()).multiply(new BigDecimal("100"))).stripTrailingZeros().toPlainString()
                    + "% / " + RoundingPolicy.money(in.getPfNextWeight().multiply(new BigDecimal("100")))
                    .stripTrailingZeros().toPlainString() + "% of the month). Earned PF base was "
                    + RoundingPolicy.money(pfBaseUncapped) + ".");
        } else if (pfCapApplied) {
            notes.add("PF base capped at the ceiling " + in.getPfNorms().ceilingLimit()
                    + " (earned base was " + RoundingPolicy.money(pfBaseUncapped) + ").");
        }
        if (esiOutcome.isSplit()) {
            notes.add("ESI norms changed on " + in.getEsiNormsNext().effectiveFrom() + ": the days before it use "
                    + "ceiling " + in.getEsiNorms().ceilingLimit() + " at " + in.getEsiNorms().employeeContribution()
                    + "%, the days from it use ceiling " + in.getEsiNormsNext().ceilingLimit() + " at "
                    + in.getEsiNormsNext().employeeContribution() + "% ("
                    + RoundingPolicy.money(BigDecimal.ONE.subtract(in.getEsiNextWeight()).multiply(new BigDecimal("100")))
                        .stripTrailingZeros().toPlainString() + "% / "
                    + RoundingPolicy.money(in.getEsiNextWeight().multiply(new BigDecimal("100")))
                        .stripTrailingZeros().toPlainString() + "% of the month). Earned ESI base was "
                    + RoundingPolicy.money(esiBaseUncapped) + ".");
        } else if (esiCapApplied) {
            notes.add("ESI base capped at the ceiling " + in.getEsiNorms().ceilingLimit()
                    + " (earned base was " + RoundingPolicy.money(esiBaseUncapped) + ").");
        }
        if (esiOutcome.isExemptAboveCeiling()) {
            notes.add("No ESI deducted — full-month ESI-eligible pay " + RoundingPolicy.money(esiContractedMonthly)
                    + " exceeds the ESI ceiling " + in.getEsiNorms().ceilingLimit() + ".");
        }
        if (!in.isPfEligible())  notes.add("No PF deducted — employee is not PF-eligible (emp_benefit_detail.is_pf = false).");
        if (!in.isEsiEligible()) {
            notes.add("No ESI deducted — employee is not ESI-eligible (emp_benefit_detail.is_esi = false).");
        } else if (!esiOutcome.isSplit() && in.getEsiNorms() != null && in.getEsiNorms().minimumLimit() != null
                && in.getEsiNorms().minimumLimit().signum() > 0
                && esiBase.compareTo(in.getEsiNorms().minimumLimit()) < 0) {
            notes.add("Earned ESI base " + RoundingPolicy.money(esiBase)
                    + " is below statutory minimum limit " + in.getEsiNorms().minimumLimit()
                    + ": ESI is charged at the below-minimum rates (employee "
                    + in.getEsiNorms().belowMinEmployee().stripTrailingZeros().toPlainString() + "%, employer "
                    + in.getEsiNorms().belowMinEmployer().stripTrailingZeros().toPlainString() + "%).");
        }

        // ── STEP 7 — employee deductions (whole rupees, two rounding modes) ──
        final BigDecimal pfEmployee  = pfOutcome.getEmployeePf();
        final BigDecimal esiEmployee = esiOutcome.getEmployeeEsi();

        // ── STEP 8 — employer contributions (never deducted from the employee) ──
        final StatutoryCalculator.EmployerPf employerPf = pfOutcome.getEmployerPf();
        final BigDecimal esiEmployer = esiOutcome.getEmployerEsi();

        // ── STEPS 9–11 — other lines, net (rounded ONCE), reporting figures ──
        final BigDecimal incentiveTotal      = nz(in.getIncentiveTotal());
        final BigDecimal attendanceReward    = nz(in.getAttendanceReward());

        final BigDecimal elEncashmentTotal   = nz(in.getElEncashmentTotal());

        // EL encashment sits outside the PF and ESI bases, which were fixed in the steps above.
        final BigDecimal totalEarnings       = grossEarned.add(incentiveTotal).add(attendanceReward)
                                                          .add(elEncashmentTotal);

        // Deduction priority. Statutory first, then contractual obligations, then recoveries.
        //
        // otherDeductionTotal is deliberately NOT capped. It carries loan EMIs, salary
        // advances and court attachments — obligations tracked by their own ledgers, which
        // book a full instalment regardless. Silently under-deducting here would desynchronise
        // payroll from those ledgers, so an over-deduction must stay visible as a negative net
        // and be resolved by a human. Only the employer-side recoveries below are capped.
        final BigDecimal statutory           = pfEmployee.add(esiEmployee);
        final BigDecimal otherDeductionTotal = nz(in.getOtherDeductionTotal());

        BigDecimal remaining = totalEarnings.subtract(statutory).subtract(otherDeductionTotal)
                                            .max(BigDecimal.ZERO);

        final BigDecimal requestedTravel     = nz(in.getTravelDeduction());
        final BigDecimal appliedTravel       = requestedTravel.min(remaining);
        remaining = remaining.subtract(appliedTravel);

        final BigDecimal requestedFood       = nz(in.getFoodDeduction());
        final BigDecimal appliedFood         = requestedFood.min(remaining);

        final BigDecimal totalDeductions     = statutory.add(otherDeductionTotal)
                                                        .add(appliedTravel).add(appliedFood);

        final BigDecimal carriedForward      = requestedTravel.subtract(appliedTravel)
                                                .add(requestedFood.subtract(appliedFood));

        if (carriedForward.signum() > 0) {
            notes.add("Recoveries capped to protect net pay. Carried forward: " + carriedForward);
        }

        // Everything is summed at full precision first, then rounded exactly once. PF and ESI are
        // already whole rupees at their own line because those figures go on the statutory challan.
        final BigDecimal netPay = RoundingPolicy.net(totalEarnings.subtract(totalDeductions));

        if (netPay.signum() < 0) {
            notes.add("NET PAY IS NEGATIVE (" + netPay + ") — deductions exceed earnings. "
                    + "This must be reviewed before disbursement.");
        }

        final BigDecimal ctcForMonth = totalEarnings
                .add(employerPf.getTotalCost())
                .add(esiEmployer);

        return SalaryComputationResult.builder()
                .empNo(in.getEmpNo())
                .salaryType(salaryType)
                .calculationType(calculationType)
                .days(days)
                .paidWeight(paidWeight)
                .denominatorDays(denominatorDays)
                .prorationFactor(factor)
                .earnedComponents(earned)
                .grossEarned(grossEarned)
                .pfBaseUncapped(pfBaseUncapped)
                .pfBase(pfBase)
                .pfCapApplied(pfCapApplied)
                .esiBaseUncapped(esiBaseUncapped)
                .esiBase(esiBase)
                .esiCapApplied(esiCapApplied)
                .pfEmployee(pfEmployee)
                .esiEmployee(esiEmployee)
                .pfEmployerTotal12(employerPf.getTotal12())
                .pfEps(employerPf.getEps())
                .pfEpf(employerPf.getEpf())
                .pfEdli(employerPf.getEdli())
                .pfAdmin(employerPf.getAdmin())
                .pfEmployerCost(employerPf.getTotalCost())
                .esiEmployer(esiEmployer)
                .incentiveTotal(incentiveTotal)
                .otherDeductionTotal(otherDeductionTotal)
                .foodDeduction(appliedFood)
                .travelDeduction(appliedTravel)
                .carriedForwardRecovery(carriedForward)
                .attendanceReward(attendanceReward)
                .elEncashmentTotal(elEncashmentTotal)
                .totalEarnings(totalEarnings)
                .totalDeductions(totalDeductions)
                .netPay(netPay)
                .ctcForMonth(ctcForMonth)
                .notes(notes)
                .build();
    }

    /**
     * Structural validation. Deliberately strict: a wrong payslip is far more expensive than a
     * failed run, and every condition here is a data fault rather than a business scenario.
     *
     * <p>Note that a <em>mid-month joiner</em> is explicitly NOT an error — it is an ordinary case,
     * handled by the caller narrowing the active window in STEP 0 and reflected in
     * {@code calendarDaysInPeriod}.</p>
     */
    /** Days a daily worker is assumed to work in a month when testing the ESI ceiling. */
    private static final int ESI_CEILING_TEST_DAYS_DAILY = 26;

    /**
     * Full-month contracted ESI-eligible pay, used only to decide whether the employee is above the
     * ESI ceiling. Independent of attendance: absence never brings someone back under the ceiling.
     * DAILY is the ESI-flagged daily rate x 26; MONTHLY is the contracted monthly amount. WEEKLY has
     * no confirmed rule, so it returns null (the ceiling stays a plain cap for it).
     */
    private static BigDecimal esiContractedMonthlyBase(SalaryComputationInput in, SalaryType salaryType) {
        if (salaryType != SalaryType.DAILY && salaryType != SalaryType.MONTHLY) {
            return null;
        }
        BigDecimal base = in.getComponents().stream()
                .filter(PayComponent::esiApplicable)
                .map(PayComponent::contractedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (salaryType == SalaryType.DAILY) {
            base = base.multiply(BigDecimal.valueOf(ESI_CEILING_TEST_DAYS_DAILY));
        }
        if (in.isIncentiveEsiApplicable() && in.getIncentiveTotal() != null) {
            base = base.add(in.getIncentiveTotal());
        }
        return base;
    }

    private static void validate(SalaryComputationInput in) {
        if (in == null) {
            throw new IllegalArgumentException("SalaryComputationInput is null.");
        }
        if (in.getSalaryType() == null) {
            throw new IllegalArgumentException(
                    "Salary type is required for employee " + in.getEmpNo()
                    + ". Refusing to guess between MONTHLY and DAILY — they are different formulas.");
        }
        if (in.getDays() == null) {
            throw new IllegalArgumentException(
                    "Attendance day buckets are required for employee " + in.getEmpNo() + ".");
        }
        if (in.getComponents() == null || in.getComponents().isEmpty()) {
            throw new IllegalArgumentException(
                    "No salary components for employee " + in.getEmpNo()
                    + ". A salary assignment with at least one earning component is required.");
        }
        if (in.getDays().absent().signum() < 0) {
            // Belt and braces: AttendanceDays.reconcile() already rejects this, but an
            // AttendanceDays built through the canonical constructor could bypass it.
            throw new IllegalArgumentException(
                    "Negative absent days for employee " + in.getEmpNo()
                    + " — attendance buckets exceed the calendar days in the period.");
        }
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}


