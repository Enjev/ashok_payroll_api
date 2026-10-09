/**
 * <h1>The Salary Calculation Engine — read this first</h1>
 *
 * <p>This package contains the <strong>entire salary arithmetic</strong> for the payroll system.
 * It is deliberately <em>pure</em>: no JPA entities, no repositories, no Spring, no I/O, no clock.
 * You give it a {@link com.jeevantech.payroll.service.salary.engine.SalaryComputationInput}
 * and it returns a {@link com.jeevantech.payroll.service.salary.engine.SalaryComputationResult}.
 * The same input always produces the same output.</p>
 *
 * <h2>Why it is built this way</h2>
 * <ul>
 *   <li><b>Testable</b> — the business team's own spreadsheet becomes a JUnit assertion that runs in
 *       milliseconds with no database. See {@code SalaryFormulaGoldenTest}.</li>
 *   <li><b>Auditable</b> — the result carries every intermediate (day buckets, factor, bases before
 *       and after capping, each statutory line), so a payslip can always explain itself.</li>
 *   <li><b>Fast</b> — a pure function over an in-memory record is microseconds. A 5,000-employee
 *       payroll run spends its time on I/O, never on arithmetic.</li>
 * </ul>
 *
 * <h2>THE FORMULA — the eleven steps</h2>
 *
 * <p>Terminology used throughout the code and comments:</p>
 * <pre>
 *   W     = worked days        (PRESENT + ON_DUTY; a half-day counts 0.5)   paid 1x
 *   O     = week-off days                                                   paid 1x, MONTHLY only
 *   H     = holiday, not worked                                             paid 1x
 *   H_dw  = holiday, WORKED  ("double wages")                               paid 2x
 *   L     = paid leave (EL / CL)                                            paid 1x
 *   A     = absent / LOP                                                    paid 0x  (DERIVED, see below)
 *   D     = denominator ("month days")
 *   P     = paid-day WEIGHT   (not a count -- a worked holiday contributes 2.0)
 *   f     = proration factor
 * </pre>
 *
 * <pre>
 * STEP 0  Period      periodStart = max(month start, date of joining)
 *                     periodEnd   = min(month end,  last working day if exited)
 *                     A shift is owned by the calendar day it STARTS on. A shift beginning
 *                     31-Aug and ending 1-Sep belongs to August.
 *
 * STEP 1  Buckets     Every calendar day in the period is exactly one of W / O / H / H_dw / L / A.
 *                     ABSENCE IS DERIVED, never read:
 *                         A = calendarDaysInPeriod - (W + O + H + H_dw + L)
 *                     If that is negative, more days were allocated than exist -> hard error,
 *                     because it is a data fault and must never become a pay decision.
 *
 * STEP 2  Denominator ACTUAL_MONTH_DAYS -> calendar days in the pay month (28-31) <-- what we use
 *                     FIXED_30_DAYS     -> 30
 *                     FIXED_26_DAYS     -> 26
 *                     Each calendar day counts ONCE in D, including a double-wage holiday.
 *                     Putting the 2x in both numerator and denominator would cancel the premium out.
 *
 * STEP 3  Week-offs   O arrives from the attendance engine ALREADY ADJUSTED. This engine performs
 *                     no week-off entitlement arithmetic. The attendance engine applies the
 *                     "one week off per six working days" rule and reclassifies any week-off day
 *                     that does not qualify as LEAVE (which is paid). Because week-off and paid
 *                     leave both weigh 1x, that reclassification does not change pay at all --
 *                     only the label and the leave ledger.
 *                     DAILY workers have no week-off concept: O is forced to zero.
 *
 * STEP 4  Weight      MONTHLY:  P = W + O + H + 2*H_dw + L      f = P / D
 *                     DAILY:    P = W +     H + 2*H_dw + L      f = P   (a day count, not a ratio)
 *                     f MAY EXCEED 1.0 when holiday-work premiums apply. That is correct and
 *                     intended. Never clamp it -- clamping silently destroys the 2x entitlement.
 *
 * STEP 5  Prorate     Each component is prorated INDIVIDUALLY at full precision:
 *                         MONTHLY  earned[k] = contracted[k] * f
 *                         DAILY    earned[k] = contracted[k] * P
 *                     Do NOT prorate the total and split it. Prorate the parts, let the total emerge.
 *                     GROSS_EARNED = sum of earned components.
 *
 * STEP 6  Bases       Assembled from FLAGGED components, never from "gross":
 *                         PF_BASE  = sum of earned[k] where master_variable.pf  = true   (BASIC + DA)
 *                         ESI_BASE = sum of earned[k] where master_variable.esi = true   (BASIC + DA + HRA + SI)
 *                                    PLUS the monthly incentive, when its variable is ESI-flagged.
 *                     Washing Allowance (WA) has BOTH flags off -- it is in the gross but in neither
 *                     base, which is why the base can never be derived from the gross.
 *
 *                     CEILINGS are FLAT CAPS ON THE EARNED BASE:
 *                         PF_BASE  = min(PF_BASE,  pf.ceilingLimit)      e.g. min(18709.68, 15000)
 *                         ESI_BASE = min(ESI_BASE, esi.ceilingLimit)     e.g. min(22000,    21000)
 *                     Three properties, all confirmed by the business:
 *                       (a) There is NO eligibility test. Every employee has PF and ESI calculated;
 *                           the ceiling only limits how much of the base is contributory.
 *                       (b) The cap is applied AFTER proration, to the earned base.
 *                       (c) The cap is NOT prorated. "The max the employee can get."
 *
 * STEP 7  Employee    PF_EMPLOYEE  = ROUND_HALF_UP(PF_BASE  * 12%,   0 rupees)   if is_pf
 *                     ESI_EMPLOYEE = ROUND_CEILING(ESI_BASE * 0.75%, 0 rupees)   if is_esi
 *                     Note the two DIFFERENT rounding modes -- this is not a style choice.
 *                     ESI rounds UP even for one paise (ESIC's own rule).
 *                     The employee side is PF 12% only: EDLI and admin are never deducted.
 *
 * STEP 8  Employer    PF_EMPLOYER_12 = ROUND_HALF_UP(PF_BASE * 12%,   0)
 *                     PF_EPS  (8.33%) = ROUND_HALF_UP(PF_BASE * 8.33%, 0)
 *                     PF_EPF  (3.67%) = PF_EMPLOYER_12 - PF_EPS     <-- A RESIDUAL, NOT A PERCENTAGE
 *                     PF_EDLI, PF_ADMIN                              <-- on top, pure company cost
 *                     ESI_EMPLOYER    = ROUND_CEILING(ESI_BASE * 3.25%, 0)
 *
 *                     WHY THE RESIDUAL MATTERS -- visible exactly at the PF cap:
 *                         base 15,000  ->  EPS = ROUND(1249.50) = 1250
 *                                          EPF = 1800 - 1250    =  550
 *                                          EPF as a direct 3.67% = ROUND(550.50) = 551  <-- 1 rupee MORE
 *                     The residual guarantees EPF + EPS == the 12% actually remitted, so the
 *                     payslip and the EPFO challan can never disagree by a rupee.
 *
 *                     ESI has employerEps / epfAdmin / edli / edliAdmin all ZERO -- they are
 *                     PF-only fields. Never apply the PF five-field summation to ESI.
 *
 * STEP 9  Other       INCENTIVE_TOTAL -- added to earnings; joins the ESI base when ESI-flagged.
 *                     DEDUCTION_TOTAL -- Professional Tax, LWF, TDS, loan instalments, canteen,
 *                                        accommodation and ad-hoc deductions, all in one bucket.
 *                     OVERTIME IS NOT PART OF PAYROLL. It is a separate manual cash flow. The
 *                     attendance engine still tracks it; this engine must never pay it, and it
 *                     must never enter the gross or the ESI base.
 *
 * STEP 10 Net         NET = ROUND_HALF_UP(GROSS_EARNED + INCENTIVE
 *                                         - PF_EMPLOYEE - ESI_EMPLOYEE - DEDUCTIONS, 0 rupees)
 *                     Everything is summed first, then rounded ONCE. The one carve-out is that
 *                     PF and ESI are already whole rupees at their own line, because those exact
 *                     figures go on the statutory challan.
 *
 * STEP 11 Reporting   TOTAL_EARNINGS  = GROSS_EARNED + INCENTIVE
 *                     TOTAL_DEDUCTION = PF_EMPLOYEE + ESI_EMPLOYEE + DEDUCTIONS
 *                     CTC_FOR_MONTH   = TOTAL_EARNINGS + PF_EMPLOYER_12 + EDLI + ADMIN + ESI_EMPLOYER
 * </pre>
 *
 * <h2>The two golden examples — the regression net</h2>
 *
 * <p>These come from {@code SALARY CALCULATION SAMPLE.xlsx} supplied by the business team,
 * <strong>corrected</strong> for one error in the sheet: it omitted ESI on the incentive. The
 * corrected nets are the authoritative figures.</p>
 *
 * <pre>
 * STAFF / MONTHLY   salary 20,000  (BASIC 7000, DA 6000, HRA 5000, WA 1000, SI 1000)
 *                   worked 25, week-off 4, absent 2  ->  D = 31, P = 29, f = 29/31
 *   BASIC 6548.39  DA 5612.90  HRA 4677.42  WA 935.48  SI 935.48
 *   GROSS 18,709.68   PF base 12,161.29   ESI base 19,424.19  (incl. 1,650 incentive)
 *   PF 12% = 1459   PF 8.33% = 1013   PF 3.67% = 446
 *   ESI 0.75% = 146                   ESI 3.25% = 632
 *   NET = 16,955      (the sheet printed 16,967 -- its ESI line said 134, should be 146)
 *
 * WORKER / DAILY    rate 500/day  (BASIC 175, DA 150, HRA 125, WA 25, SI 25)
 *                   worked 25  ->  P = 25
 *   GROSS 12,500.00   PF base 8,125.00   ESI base 12,875.00  (incl. 1,000 incentive)
 *   PF 12% = 975    PF 8.33% = 677    PF 3.67% = 298
 *   ESI 0.75% = 97                    ESI 3.25% = 419
 *   NET = 10,628      (the sheet printed 10,635 -- its ESI line said 90, should be 97)
 * </pre>
 *
 * <h2>Rules for anyone (human or AI) changing this package</h2>
 * <ol>
 *   <li><b>No change merges without a golden test</b> that fails before it and passes after.</li>
 *   <li><b>Keep it pure.</b> If you need a repository or the current time, you are in the wrong
 *       class — gather the data in {@code SalaryCalculationService} and pass it in.</li>
 *   <li><b>Never match a pay component by its English name.</b> Use the {@code pf} / {@code esi}
 *       flags. Renaming a master variable must never silently zero a statutory base.</li>
 *   <li><b>Never round an intermediate.</b> Round only where a step above says to.</li>
 *   <li><b>Never clamp the proration factor to 1.0.</b> See STEP 4.</li>
 * </ol>
 *
 * <h2>Known deferred item</h2>
 * <p>{@code TODO(R12)}: ESI's {@code minimum_limit} (₹2,600 in the reference data) is deliberately
 * NOT applied. Its semantics are undefined — it could be a floor on the contributory base, an
 * eligibility floor, or an employee-share exemption with the employer still contributing. The
 * business asked us to defer it. It only bites when the earned ESI base falls below ₹2,600, which a
 * daily worker with a short month can reach. See {@link StatutoryCalculator} for the exact site.</p>
 *
 * @see com.jeevantech.payroll.service.salary.engine.SalaryFormula
 * @see com.jeevantech.payroll.service.salary.SalaryCalculationService
 */
// ====================================================================================================
// CRITICAL NOTICE TO DEVELOPERS:
// The Salary Engine is built properly, fully verified, and working fine as expected in production.
// Do NOT modify or refactor existing calculation logic unless there is an approved new requirement.
// Before making ANY changes to this engine, you MUST check with and get approval from:
// SDE-1 Developer: Ebi Samuel (ebi.dev26@gmail.com and ebi@jeevantech.in)
// ====================================================================================================
package com.jeevantech.payroll.service.salary.engine;
