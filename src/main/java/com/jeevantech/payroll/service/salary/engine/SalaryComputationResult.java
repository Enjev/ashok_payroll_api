package com.jeevantech.payroll.service.salary.engine;

import lombok.Builder;
import lombok.Getter;
import lombok.ToString;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * The complete output of one salary calculation — <b>including every intermediate</b>.
 *
 * <p>Nothing here is optional detail. This object is the payslip's justification record: it is what
 * lets someone answer "why was this person paid that?" six months later without re-deriving
 * anything, and it is what gets persisted onto {@code payroll_run_entry} as input provenance so a
 * rerun can be compared against the original.</p>
 *
 * <p>If you find yourself wanting a number that is computed inside {@link SalaryFormula} but not
 * exposed here, expose it. An intermediate that only exists on the stack cannot be audited.</p>
 */
@Getter
@Builder
@ToString
public class SalaryComputationResult {

    // ── identity and configuration ───────────────────────────────────────────
    private final String empNo;
    private final SalaryType salaryType;
    private final CalculationType calculationType;

    // ── STEP 1–4: attendance and proration ───────────────────────────────────
    /** The day buckets, with absence derived as the residual. */
    private final AttendanceDays days;
    /** Paid-day WEIGHT P. Not a count — a worked holiday contributes 2.0. */
    private final BigDecimal paidWeight;
    /** Denominator D. Zero for DAILY, which has no denominator. */
    private final int denominatorDays;
    /**
     * Proration factor f, at full precision.
     * MONTHLY: {@code P / D} (e.g. 29/31 = 0.935484). DAILY: equal to {@code P} (a day count).
     * <b>May exceed 1.0</b> when holiday-work premiums apply — that is correct, never clamp it.
     */
    private final BigDecimal prorationFactor;

    // ── STEP 5: earnings ─────────────────────────────────────────────────────
    /** Each component with its prorated earned amount, at full precision. */
    @Builder.Default
    private final List<EarnedComponent> earnedComponents = new ArrayList<>();
    /** Sum of the earned components, at full precision. */
    private final BigDecimal grossEarned;

    // ── STEP 6: statutory bases, before and after the flat cap ───────────────
    /** PF base assembled from {@code pf}-flagged components, before the ceiling. */
    private final BigDecimal pfBaseUncapped;
    /** PF base after {@code min(base, ceiling)}. Equal to the uncapped value when under the cap. */
    private final BigDecimal pfBase;
    /** True when the PF ceiling actually bit — surfaced so a payslip can say so. */
    private final boolean pfCapApplied;

    /** ESI base from {@code esi}-flagged components plus the incentive, before the ceiling. */
    private final BigDecimal esiBaseUncapped;
    /** ESI base after {@code min(base, ceiling)}. */
    private final BigDecimal esiBase;
    /** True when the ESI ceiling actually bit. */
    private final boolean esiCapApplied;

    // ── STEP 7: employee deductions (whole rupees) ────────────────────────────
    /** PF 12% of the PF base, {@code ROUND_HALF_UP} to whole rupees. Zero when not PF-eligible. */
    private final BigDecimal pfEmployee;
    /** ESI 0.75% of the ESI base, {@code CEILING} to whole rupees. Zero when not ESI-eligible. */
    private final BigDecimal esiEmployee;

    // ── STEP 8: employer contributions (whole rupees) ─────────────────────────
    /** The employer's statutory 12% of the PF base. {@code pfEps + pfEpf} equals this exactly. */
    private final BigDecimal pfEmployerTotal12;
    /** EPS 8.33% — the pension-scheme share. {@code ROUND_HALF_UP}. */
    private final BigDecimal pfEps;
    /**
     * EPF 3.67% — <b>derived as {@code pfEmployerTotal12 - pfEps}</b>, not as its own percentage.
     * At a base of exactly 15,000 the residual gives 550 while a direct 3.67% would give 551; the
     * residual is what keeps EPF + EPS equal to the 12% actually remitted, so the payslip and the
     * EPFO challan can never disagree by a rupee.
     */
    private final BigDecimal pfEpf;
    /** EDLI — company cost, never deducted from the employee. */
    private final BigDecimal pfEdli;
    /** EPF admin charges — company cost, never deducted. */
    private final BigDecimal pfAdmin;
    /** {@code pfEmployerTotal12 + pfEdli + pfAdmin} — the full employer PF cost (13.00% typically). */
    private final BigDecimal pfEmployerCost;
    /** ESI 3.25% of the ESI base, {@code CEILING}. ESI has no EPS/admin/EDLI components. */
    private final BigDecimal esiEmployer;

    // ── STEP 9–11: other lines, net and reporting ─────────────────────────────
    private final BigDecimal incentiveTotal;
    private final BigDecimal otherDeductionTotal;
    /** {@code grossEarned + incentiveTotal}. */
    private final BigDecimal totalEarnings;
    /** {@code pfEmployee + esiEmployee + otherDeductionTotal + foodDeduction}. */
    private final BigDecimal totalDeductions;
    /** The evaluated food deduction (already included in totalDeductions) */
    private final BigDecimal foodDeduction;
    /** The evaluated travel deduction (already included in totalDeductions) */
    private final BigDecimal travelDeduction;
    /** Any recovery amount (food + travel + other) that could not be deducted this month due to zero/low net pay */
    private final BigDecimal carriedForwardRecovery;
    /** The evaluated attendance reward (already included in totalEarnings) */
    private final BigDecimal attendanceReward;
    /** Earned Leave paid out this month (already included in totalEarnings, outside the PF/ESI bases). */
    private final BigDecimal elEncashmentTotal;
    /** Net pay, {@code ROUND_HALF_UP} to whole rupees, rounded exactly once at the end. */
    private final BigDecimal netPay;
    /** {@code totalEarnings + pfEmployerCost + esiEmployer} — cost to company for the month. */
    private final BigDecimal ctcForMonth;

    /**
     * Human-readable explanations of anything notable — a cap that bit, a zero deduction because the
     * employee is not PF-eligible, a factor above 1.0 from holiday work. These go on the payslip
     * "show the working" view and into the run log.
     */
    @Builder.Default
    private final List<String> notes = new ArrayList<>();

    /** Convenience for the payslip and for tests. */
    public BigDecimal grossForDisplay()   { return RoundingPolicy.money(grossEarned); }
    public BigDecimal pfBaseForDisplay()  { return RoundingPolicy.money(pfBase); }
    public BigDecimal esiBaseForDisplay() { return RoundingPolicy.money(esiBase); }
}
