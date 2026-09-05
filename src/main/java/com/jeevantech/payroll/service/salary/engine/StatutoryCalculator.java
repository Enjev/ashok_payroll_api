package com.jeevantech.payroll.service.salary.engine;

import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * STEPS 6, 7 and 8 — PF and ESI: their bases, their ceilings, their percentages and their two
 * different rounding modes.
 *
 * <p>Pure and static. Everything it needs arrives as arguments.</p>
 *
 * <h2>The three things this class exists to get right</h2>
 *
 * <p><b>1. A base is a sum of FLAGGED components, never "the gross".</b>
 * PF base = components with {@code pf = true} (BASIC + DA). ESI base = components with
 * {@code esi = true} (BASIC + DA + HRA + SI) plus the incentive when it is ESI-flagged. Washing
 * Allowance has both flags off, so it is in the gross but in neither base. The previous engine used
 * the whole prorated gross for ESI and the single component literally named {@code "Basic"} for PF;
 * both produced plausible-looking but materially wrong figures — a 47% under-deduction of employee
 * PF on the golden example.</p>
 *
 * <p><b>2. The ceiling is a flat cap on the earned base — not an eligibility test.</b>
 * {@code base = min(base, ceiling)}. Every employee has PF and ESI calculated; the ceiling only
 * limits how much of the base is contributory. The cap is applied after proration and is itself
 * <em>not</em> prorated. See {@link BenefitNormsSnapshot} for the compliance note on ESI.</p>
 *
 * <p><b>3. PF and ESI round differently, and EPF is a residual.</b>
 * PF uses {@code ROUND_HALF_UP} to whole rupees; ESI always rounds <em>up</em>, even for one paise.
 * The employer's 3.67% EPF share is computed as {@code 12% − 8.33%}, not as its own percentage —
 * at a base of exactly 15,000 the residual gives 550 where a direct 3.67% would give 551, and only
 * the residual keeps EPF + EPS equal to the 12% actually remitted.</p>
 */
public final class StatutoryCalculator {

    private StatutoryCalculator() { }

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal TWELVE  = new BigDecimal("12");

    // ─────────────────────────────────────────────────────────────────────────
    //  STEP 6 — bases
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * PF base: the sum of earned components whose {@code pf} flag is on, at full precision and
     * before any ceiling.
     */
    public static BigDecimal pfBaseUncapped(List<EarnedComponent> earned) {
        return earned.stream()
                .filter(EarnedComponent::pfApplicable)
                .map(EarnedComponent::earnedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * ESI base: the sum of earned components whose {@code esi} flag is on, <b>plus the incentive</b>
     * when the incentive variable is itself ESI-flagged. Full precision, before any ceiling.
     *
     * <p>The incentive term is the one line the supplied spreadsheet got wrong — it omitted ESI on
     * the incentive, which is why the corrected golden nets are ₹16,955 and ₹10,628 rather than the
     * printed ₹16,967 and ₹10,635.</p>
     */
    public static BigDecimal esiBaseUncapped(List<EarnedComponent> earned,
                                             BigDecimal incentiveTotal,
                                             boolean incentiveEsiApplicable) {
        BigDecimal base = earned.stream()
                .filter(EarnedComponent::esiApplicable)
                .map(EarnedComponent::earnedAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (incentiveEsiApplicable && incentiveTotal != null) {
            base = base.add(incentiveTotal);
        }
        return base;
    }

    /**
     * Apply the ceiling as a flat cap: {@code min(base, ceiling)}.
     *
     * <p>Not prorated, and not an eligibility test. Business example: a daily worker whose monthly
     * ESI base accumulates to about ₹22,000 contributes on ₹21,000.</p>
     *
     * <p><b>TODO(R12):</b> {@code norms.minimumLimit()} is deliberately <b>not</b> applied here.
     * ESI carries a minimum of ₹2,600 in the reference data and its semantics are undefined — it
     * could be a floor on the contributory base ({@code clamp(base, 2600, 21000)}), an eligibility
     * floor (no ESI below it), or an employee-share exemption with the employer still paying 3.25%.
     * The business asked us to defer it and revisit later. It only bites when the earned ESI base
     * falls below ₹2,600, which a daily worker with a short month can reach — e.g. 5 days at ₹475/day
     * of ESI-flagged components is ₹2,375. PF's minimum is 0, so PF is unaffected either way.
     * When this is answered, the change belongs exactly here.</p>
     */
    public static BigDecimal applyCeiling(BigDecimal base, BenefitNormsSnapshot norms) {
        if (norms == null || !norms.hasCeiling()) {
            return base;
        }
        return base.min(norms.ceilingLimit());
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  STEP 7 — employee deductions
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Employee PF: {@code ROUND_HALF_UP(base × employeeContribution%, 0 rupees)}.
     *
     * <p>The only gate is {@code eligible} ({@code emp_benefit_detail.is_pf}). There is no
     * salary-threshold test, and PF's {@code minimumLimit} is 0 in the reference data so the old
     * "basic must reach the minimum" branch was dead logic and has been removed.</p>
     */
    public static BigDecimal employeePf(BigDecimal pfBase, BenefitNormsSnapshot pfNorms, boolean eligible) {
        if (!eligible || pfNorms == null) return BigDecimal.ZERO;
        return RoundingPolicy.pf(percentOf(pfBase, pfNorms.employeeContribution()));
    }

    /**
     * Employee ESI: {@code CEILING(base × employeeContribution%, 0 rupees)}.
     *
     * <p>Rounds <b>up</b>, even for one paise. On the golden STAFF example the raw figure is
     * 145.681451… which becomes <b>146</b>; {@code HALF_UP} would give 145 and under-report.</p>
     *
     * <p><b>Option B (Minimum Limit Floor):</b> When the earned ESI base is below the statutory
     * minimum limit (₹2,600 in reference data), ESI is not deducted (returns 0).</p>
     */
    public static BigDecimal employeeEsi(BigDecimal esiBase, BenefitNormsSnapshot esiNorms, boolean eligible) {
        if (!eligible || esiNorms == null) return BigDecimal.ZERO;
        if (esiNorms.minimumLimit() != null && esiNorms.minimumLimit().signum() > 0) {
            if (esiBase.compareTo(esiNorms.minimumLimit()) < 0) {
                return BigDecimal.ZERO;
            }
        }
        return RoundingPolicy.esi(percentOf(esiBase, esiNorms.employeeContribution()));
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  STEP 8 — employer contributions
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * The employer's PF cost, decomposed. Never deducted from the employee.
     *
     * <pre>
     *   total12 = ROUND_HALF_UP(base * 12%)
     *   eps     = ROUND_HALF_UP(base * employerEps%)      typically 8.33%
     *   epf     = total12 - eps                            <-- RESIDUAL, not a percentage
     *   edli    = base * edli%                             company cost
     *   admin   = base * (epfAdmin% + edliAdmin%)          company cost
     *   cost    = total12 + edli + admin                   typically 13.00% of base
     * </pre>
     *
     * <p>At a base of exactly 15,000 with the reference percentages:
     * {@code total12 = 1800}, {@code eps = ROUND(1249.50) = 1250}, {@code epf = 550}. A direct
     * 3.67% would give {@code ROUND(550.50) = 551}, and {@code 551 + 1250 = 1801 ≠ 1800} — the
     * payslip and the EPFO challan would disagree by a rupee every month. The residual removes that
     * class of bug entirely.</p>
     */
    public static EmployerPf employerPf(BigDecimal pfBase, BenefitNormsSnapshot pfNorms, boolean eligible) {
        if (!eligible || pfNorms == null) {
            return EmployerPf.builder()
                    .total12(BigDecimal.ZERO).eps(BigDecimal.ZERO).epf(BigDecimal.ZERO)
                    .edli(BigDecimal.ZERO).admin(BigDecimal.ZERO).totalCost(BigDecimal.ZERO)
                    .build();
        }
        BigDecimal total12 = RoundingPolicy.pf(percentOf(pfBase, TWELVE));
        BigDecimal eps     = RoundingPolicy.pf(percentOf(pfBase, pfNorms.employerEps()));
        BigDecimal epf     = total12.subtract(eps);   // RESIDUAL — see javadoc
        BigDecimal edli    = RoundingPolicy.money(percentOf(pfBase, pfNorms.edli()));
        BigDecimal admin   = RoundingPolicy.money(
                percentOf(pfBase, pfNorms.epfAdmin().add(pfNorms.edliAdmin())));

        return EmployerPf.builder()
                .total12(total12)
                .eps(eps)
                .epf(epf)
                .edli(edli)
                .admin(admin)
                .totalCost(total12.add(edli).add(admin))
                .build();
    }

    /**
     * Employer ESI: {@code CEILING(base × employerContribution%, 0 rupees)} — 3.25% typically.
     *
     * <p><b>ESI has no EPS, admin or EDLI components</b>: all four of those fields are zero on the
     * ESI norms row. Never route ESI through the PF five-field summation, or the employer cost comes
     * out as 3.25% of something plus zero four times — which happens to be right today and would
     * silently break the moment someone typed a value into an ESI field that does not apply.</p>
     */
    public static BigDecimal employerEsi(BigDecimal esiBase, BenefitNormsSnapshot esiNorms, boolean eligible) {
        if (!eligible || esiNorms == null) return BigDecimal.ZERO;
        if (esiNorms.minimumLimit() != null && esiNorms.minimumLimit().signum() > 0) {
            if (esiBase.compareTo(esiNorms.minimumLimit()) < 0) {
                return BigDecimal.ZERO;
            }
        }
        return RoundingPolicy.esi(percentOf(esiBase, esiNorms.employerContribution()));
    }

    /** {@code amount × percent / 100}, kept at full precision. */
    private static BigDecimal percentOf(BigDecimal amount, BigDecimal percent) {
        if (amount == null || percent == null) return BigDecimal.ZERO;
        return amount.multiply(percent)
                .divide(HUNDRED, RoundingPolicy.INTERMEDIATE_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * The employer's PF cost broken into the lines that appear on the challan.
     *
     * <p>{@link #epf} + {@link #eps} always equals {@link #total12} exactly, by construction. The
     * previous engine summed all five percentages into a single {@code pfEmployer} figure, which
     * destroyed the split irrecoverably and made challan reconciliation impossible from a payslip.</p>
     */
    @Getter
    @Builder
    public static class EmployerPf {
        /** The statutory 12% — {@code eps + epf} equals this exactly. */
        private final BigDecimal total12;
        /** EPS 8.33% — pension scheme share, whole rupees. */
        private final BigDecimal eps;
        /** EPF 3.67% — the residual {@code total12 − eps}, whole rupees. */
        private final BigDecimal epf;
        /** EDLI — company cost, never deducted. */
        private final BigDecimal edli;
        /** EPF admin + EDLI admin — company cost, never deducted. */
        private final BigDecimal admin;
        /** {@code total12 + edli + admin} — 13.00% of base with the reference percentages. */
        private final BigDecimal totalCost;
    }
}
