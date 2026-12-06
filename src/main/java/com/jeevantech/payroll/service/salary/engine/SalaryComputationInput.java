package com.jeevantech.payroll.service.salary.engine;

import lombok.Builder;
import lombok.Getter;
import lombok.ToString;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything one employee's salary calculation needs, as an immutable snapshot.
 *
 * <p>This is the boundary of the pure engine. {@code SalaryCalculationService} gathers all of it
 * from the database in bulk, then hands it over; {@link SalaryFormula} never queries anything. That
 * separation is what makes the golden tests possible (no Spring, no database, milliseconds) and what
 * makes a 5,000-employee run cheap (one bulk fetch, N in-memory computes, one batched write).</p>
 *
 * <h2>Deliberately absent: overtime</h2>
 * <p>There is no overtime field. Overtime is <b>not part of payroll</b> — it is a separate manual
 * cash flow. The attendance engine still tracks and approves it, but it must never enter the gross
 * or the ESI base. The old engine added it to both, which inflated ESI for anyone with approved OT.</p>
 *
 * @see SalaryFormula
 * @see com.jeevantech.payroll.service.salary.engine
 */
@Getter
@Builder
@ToString
public class SalaryComputationInput {

    /** Employee number — carried through for traceability and error messages only. */
    private final String empNo;

    /** MONTHLY or DAILY. Decides which proration strategy runs. */
    private final SalaryType salaryType;

    /**
     * How the denominator D is chosen for MONTHLY. From
     * {@code master_salary_calculation_settings.calculation_type}. Ignored for DAILY, which has no
     * denominator — its factor is a day count.
     */
    private final CalculationType calculationType;

    /**
     * The contracted salary components with their PF/ESI flags. For MONTHLY these are full-month
     * amounts; for DAILY they are per-day amounts. Their sum is the contracted salary.
     */
    @Builder.Default
    private final List<PayComponent> components = new ArrayList<>();

    /** The day buckets (STEP 1), with absence already derived as the residual. */
    private final AttendanceDays days;

    @Builder.Default
    private final BigDecimal holidayMultiplier = BigDecimal.valueOf(2);

    /**
     * {@code emp_benefit_detail.is_pf}. The <b>only</b> PF gate — there is no salary-threshold
     * eligibility test.
     *
     * <p>Note {@code is_pf} defaults to {@code false} on the entity. A <em>missing</em>
     * benefit-detail row must be treated as a validation error by the caller, never silently as
     * "not eligible", or PF quietly stops for people who should have it.</p>
     */
    private final boolean pfEligible;

    /**
     * True when the employee is 58 or over: no EPS (pension) share is paid, so the employer's whole
     * 12% goes to EPF. Does not change the employee deduction or the total.
     */
    private final boolean pfEpsExempt;

    /** {@code emp_benefit_detail.is_esi}. Same reasoning as {@link #pfEligible}. */
    private final boolean esiEligible;

    /**
     * Sum of this pay month's INCENTIVE variables. Added to earnings <em>after</em> the components
     * are prorated — it is not itself prorated.
     */
    @Builder.Default
    private final BigDecimal incentiveTotal = BigDecimal.ZERO;

    /**
     * Whether the incentive joins the ESI base. Confirmed as <b>true</b> by the business, and it is
     * the one line where the supplied spreadsheet was wrong: it omitted ESI on the incentive, which
     * is why the corrected golden nets are ₹16,955 and ₹10,628 rather than the printed ₹16,967 and
     * ₹10,635. Kept configurable because it is a per-variable {@code esi} flag in the master.
     */
    @Builder.Default
    private final boolean incentiveEsiApplicable = true;

    /**
     * The deduction bucket: Professional Tax, LWF, TDS, loan/advance instalments, canteen,
     * accommodation and any ad-hoc deduction. Per the business these are all one bucket for the net
     * calculation; they are still stored as separate named lines so PT and LWF can be reported
     * individually and an employee can be told what was deducted.
     */
    @Builder.Default
    private final BigDecimal otherDeductionTotal = BigDecimal.ZERO;

    @Builder.Default
    private final BigDecimal foodDeduction = BigDecimal.ZERO;

    @Builder.Default
    private final BigDecimal travelDeduction = BigDecimal.ZERO;

    @Builder.Default
    private final BigDecimal attendanceReward = BigDecimal.ZERO;

    /**
     * Earned Leave HR chose to pay out this month. Added to earnings and net pay but, unlike the
     * incentive, <b>never</b> to the PF or ESI base: leave encashment is not statutory wages.
     */
    @Builder.Default
    private final BigDecimal elEncashmentTotal = BigDecimal.ZERO;

    /** PF norms in force for the pay month, selected by {@code effective_from}. */
    private final BenefitNormsSnapshot pfNorms;

    /**
     * PF norms that take effect part-way through the pay month (for example a ceiling revision
     * effective on the 16th), or null when the whole month is under {@link #pfNorms}.
     *
     * <p>When set, PF is computed once under each set of norms and the two results are blended by
     * calendar days: the days before the effective date use {@link #pfNorms}, the days from it
     * onward use this.</p>
     */
    private final BenefitNormsSnapshot pfNormsNext;

    /**
     * Share of the pay month, between 0 and 1, that falls on or after the date {@link #pfNormsNext}
     * takes effect (calendar days from that date to month end divided by days in the month).
     * Ignored when {@link #pfNormsNext} is null.
     */
    @Builder.Default
    private final BigDecimal pfNextWeight = BigDecimal.ZERO;

    /** ESI norms in force for the pay month, selected by {@code effective_from}. */
    private final BenefitNormsSnapshot esiNorms;

    /**
     * Days of the pay period PF covers (see {@link EligibilityWindow}), out of {@link #pfPeriodDays}.
     * Null means the whole period. PF is then worked out on that share of the earned PF base.
     */
    private final Integer pfEligibleDays;
    private final Integer pfPeriodDays;

    /** Days of the pay period ESI covers, out of {@link #esiPeriodDays}. Null means the whole period. */
    private final Integer esiEligibleDays;
    private final Integer esiPeriodDays;

    /** ESI norms that take effect part-way through the pay month, or null (see {@link #pfNormsNext}). */
    private final BenefitNormsSnapshot esiNormsNext;

    /** Share of the month (0..1) on or after {@link #esiNormsNext}'s effective date. */
    @Builder.Default
    private final BigDecimal esiNextWeight = BigDecimal.ZERO;
}

