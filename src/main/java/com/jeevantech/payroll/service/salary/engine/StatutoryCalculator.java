package com.jeevantech.payroll.service.salary.engine;

import com.jeevantech.payroll.entity.master.AboveCeilingBase;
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
 * <p><b>2. Who pays what is read from the Benefits Norms master, per tier.</b>
 * A wage below the minimum limit, within the limits, or above the ceiling limit each carries its own
 * Employee % and Employer %; above the ceiling the master also says whether the rates apply to the
 * ceiling amount or to the actual wage. See {@link BenefitNormsSnapshot}. Nothing about the tiers is
 * hardcoded here: PF and ESI differ only in their master rows.</p>
 *
 * <p><b>3. PF and ESI round differently, and EPF is a residual.</b>
 * PF uses {@code ROUND_HALF_UP} to whole rupees; ESI always rounds <em>up</em>, even for one paise.
 * The employer's EPF share is computed as total employer share (12%) {@code − 8.33%} EPS, not as its own percentage —
 * at a base of exactly 15,000 the residual gives 550 where a direct 3.67% would give 551, and only
 * the residual keeps EPF + EPS equal to the 12% actually remitted.</p>
 */
public final class StatutoryCalculator {

    private StatutoryCalculator() { }

    private static final BigDecimal HUNDRED = new BigDecimal("100");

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
     * Apply the ceiling as a flat cap: {@code min(base, ceiling)}. Used for the ceiling-based
     * above-ceiling tier and as the ESI base when no full-month contracted pay is available.
     *
     * <p>Not prorated. Business example: a daily worker whose monthly ESI base accumulates to about
     * ₹22,000 contributes on ₹21,000.</p>
     */
    public static BigDecimal applyCeiling(BigDecimal base, BenefitNormsSnapshot norms) {
        if (norms == null || !norms.hasCeiling()) {
            return base;
        }
        return base.min(norms.ceilingLimit());
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Tiers — which base and which rates apply to a wage
    // ─────────────────────────────────────────────────────────────────────────

    /** The contributory base and the Employee % / total Employer % that apply to one wage. */
    private record Tier(BigDecimal base, BigDecimal employeePct, BigDecimal employerPct,
                        boolean capApplied, boolean exempt) { }

    private static Tier flat(BigDecimal base) {
        return new Tier(base, BigDecimal.ZERO, BigDecimal.ZERO, false, false);
    }

    /**
     * PF tier for an <b>uncapped</b> base: above the ceiling, below a positive minimum, or within.
     * The above-ceiling tier uses the master's rates on the ceiling or on the actual wage.
     */
    private static Tier pfTier(BigDecimal uncapped, BenefitNormsSnapshot norms) {
        if (norms == null) return flat(uncapped);
        if (norms.hasCeiling() && uncapped.compareTo(norms.ceilingLimit()) > 0) {
            BigDecimal base = norms.aboveCeilingBase() == AboveCeilingBase.CEILING
                    ? norms.ceilingLimit() : uncapped;
            return new Tier(base, norms.aboveCeilingEmployee(), norms.aboveCeilingEmployer(),
                    base.compareTo(uncapped) < 0, false);
        }
        if (norms.minimumLimit().signum() > 0 && uncapped.compareTo(norms.minimumLimit()) < 0) {
            return new Tier(uncapped, norms.belowMinEmployee(), norms.belowMinEmployer(), false, false);
        }
        return new Tier(uncapped, norms.employeeContribution(), norms.withinEmployerTotal(), false, false);
    }

    /**
     * ESI tier. The above-ceiling tier is chosen by the full-month contracted pay (null means it
     * cannot apply, and the ceiling is then only a cap on the base). When the above-ceiling rates are
     * both zero nobody pays, so the base is reported as zero and the tier is marked exempt.
     */
    private static Tier esiTier(BigDecimal uncapped, BigDecimal contractedMonthlyBase,
                                BenefitNormsSnapshot norms) {
        if (norms == null) return flat(uncapped);
        if (aboveEsiCeiling(contractedMonthlyBase, norms)) {
            boolean exempt = norms.aboveCeilingEmployee().signum() == 0
                    && norms.aboveCeilingEmployer().signum() == 0;
            BigDecimal base = exempt ? BigDecimal.ZERO
                    : norms.aboveCeilingBase() == AboveCeilingBase.CEILING
                        ? norms.ceilingLimit().min(uncapped) : uncapped;
            return new Tier(base, norms.aboveCeilingEmployee(), norms.aboveCeilingEmployer(),
                    !exempt && base.compareTo(uncapped) < 0, exempt);
        }
        BigDecimal base = applyCeiling(uncapped, norms);
        boolean cap = base.compareTo(uncapped) < 0;
        if (norms.minimumLimit().signum() > 0 && base.compareTo(norms.minimumLimit()) < 0) {
            return new Tier(base, norms.belowMinEmployee(), norms.belowMinEmployer(), cap, false);
        }
        return new Tier(base, norms.employeeContribution(), norms.withinEmployerTotal(), cap, false);
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  STEP 7 — employee deductions
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Employee PF: {@code ROUND_HALF_UP(base × employee%, 0 rupees)} at the tier the base falls in.
     * The only gate is {@code eligible} ({@code emp_benefit_detail.is_pf}).
     */
    public static BigDecimal employeePf(BigDecimal pfBase, BenefitNormsSnapshot pfNorms, boolean eligible) {
        if (!eligible || pfNorms == null) return BigDecimal.ZERO;
        Tier t = pfTier(pfBase, pfNorms);
        return RoundingPolicy.pf(percentOf(t.base(), t.employeePct()));
    }

    /**
     * Employee ESI: {@code CEILING(base × employee%, 0 rupees)} at the tier the base falls in.
     *
     * <p>Rounds <b>up</b>, even for one paise. On the golden STAFF example the raw figure is
     * 145.681451… which becomes <b>146</b>; {@code HALF_UP} would give 145 and under-report.</p>
     *
     * <p>Below the minimum limit the master's below-minimum rates apply (the employer bears both
     * shares in the reference data, so the employee pays nothing).</p>
     */
    public static BigDecimal employeeEsi(BigDecimal esiBase, BenefitNormsSnapshot esiNorms, boolean eligible) {
        if (!eligible || esiNorms == null) return BigDecimal.ZERO;
        Tier t = esiTier(esiBase, null, esiNorms);
        return RoundingPolicy.esi(percentOf(t.base(), t.employeePct()));
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  STEP 8 — employer contributions
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * The employer's PF cost, decomposed. Never deducted from the employee.
     *
     * <pre>
     *   total12 = ROUND_HALF_UP(base * employer%)           tier's total employer share, 12% by default
     *   eps     = ROUND_HALF_UP(base * employerEps%)        typically 8.33%, never above total12
     *   epf     = total12 - eps                              <-- RESIDUAL, not a percentage
     *   edli    = base * edli%                               company cost
     *   admin   = base * (epfAdmin% + edliAdmin%)            company cost
     *   cost    = total12 + edli + admin                     typically 13.00% of base
     * </pre>
     *
     * <p>At a base of exactly 15,000 with the reference percentages:
     * {@code total12 = 1800}, {@code eps = ROUND(1249.50) = 1250}, {@code epf = 550}. A direct
     * 3.67% would give {@code ROUND(550.50) = 551}, and {@code 551 + 1250 = 1801 ≠ 1800} — the
     * payslip and the EPFO challan would disagree by a rupee every month. The residual removes that
     * class of bug entirely.</p>
     */
    public static EmployerPf employerPf(BigDecimal pfBase, BenefitNormsSnapshot pfNorms, boolean eligible) {
        if (!eligible || pfNorms == null) return zeroEmployerPf();
        Tier t = pfTier(pfBase, pfNorms);
        return employerPfAt(t, pfNorms, false);
    }

    private static EmployerPf zeroEmployerPf() {
        return EmployerPf.builder()
                .total12(BigDecimal.ZERO).eps(BigDecimal.ZERO).epf(BigDecimal.ZERO)
                .edli(BigDecimal.ZERO).admin(BigDecimal.ZERO).totalCost(BigDecimal.ZERO)
                .build();
    }

    private static EmployerPf employerPfAt(Tier t, BenefitNormsSnapshot pfNorms, boolean epsExempt) {
        BigDecimal total12 = RoundingPolicy.pf(percentOf(t.base(), t.employerPct()));
        // A member aged 58 or over no longer takes part in the pension scheme: the whole employer
        // share goes to EPF (the residual below then equals total12).
        BigDecimal eps     = epsExempt ? BigDecimal.ZERO
                : RoundingPolicy.pf(percentOf(t.base(), pfNorms.employerEps())).min(total12);
        BigDecimal epf     = total12.subtract(eps);   // RESIDUAL — see javadoc
        BigDecimal edli    = RoundingPolicy.money(percentOf(t.base(), pfNorms.edli()));
        BigDecimal admin   = RoundingPolicy.money(
                percentOf(t.base(), pfNorms.epfAdmin().add(pfNorms.edliAdmin())));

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
     * Employer ESI: {@code CEILING(base × employer%, 0 rupees)} at the tier the base falls in —
     * 3.25% within the limits. Below the minimum limit the master's below-minimum employer rate
     * applies (employee + employer share in the reference data).
     *
     * <p><b>ESI has no EPS, admin or EDLI components</b>: never route ESI through the PF
     * five-field summation.</p>
     */
    public static BigDecimal employerEsi(BigDecimal esiBase, BenefitNormsSnapshot esiNorms, boolean eligible) {
        if (!eligible || esiNorms == null) return BigDecimal.ZERO;
        Tier t = esiTier(esiBase, null, esiNorms);
        return RoundingPolicy.esi(percentOf(t.base(), t.employerPct()));
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  PF as one outcome — handles a norms change that takes effect mid-month
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Everything PF produces for one employee and month: the contributory base, whether the
     * ceiling bit, the employee deduction and the employer split.
     */
    @Getter
    @Builder
    public static class PfOutcome {
        private final BigDecimal base;
        private final boolean capApplied;
        private final BigDecimal employeePf;
        private final EmployerPf employerPf;
        /** True when the month straddled a norms change and the figures are a day-weighted blend. */
        private final boolean split;
    }

    /**
     * PF for the month. With no mid-month change the base falls in one tier (below minimum, within,
     * above ceiling) and that tier's rates apply, so months without a change are unaffected.
     *
     * <p>When {@code nextNorms} takes effect part-way through the month, PF is worked out for the
     * full month under each set of norms (each with its own tiers and percentages) and the two are
     * combined by calendar days: {@code (1 − w) × old + w × new}, where {@code w} is the share of the
     * month on or after the effective date. The blend is done on unrounded figures and rounded once
     * per line, in the same way as the normal path, and EPF stays the residual
     * {@code total12 − eps} so EPF + EPS equals the employer share remitted.</p>
     *
     * @param nextWeight share of the month (0..1) on or after {@code nextNorms}' effective date
     */
    public static PfOutcome pf(BigDecimal pfBaseUncapped,
                               BenefitNormsSnapshot norms,
                               BenefitNormsSnapshot nextNorms,
                               BigDecimal nextWeight,
                               boolean eligible) {
        return pf(pfBaseUncapped, norms, nextNorms, nextWeight, eligible, false);
    }

    /**
     * As above. With {@code epsExempt} (the member is 58 or over) the employer's EPS is zero and the
     * whole employer share is EPF; the employee deduction and the total are unchanged.
     */
    public static PfOutcome pf(BigDecimal pfBaseUncapped,
                               BenefitNormsSnapshot norms,
                               BenefitNormsSnapshot nextNorms,
                               BigDecimal nextWeight,
                               boolean eligible,
                               boolean epsExempt) {
        boolean split = norms != null && nextNorms != null && nextWeight != null
                && nextWeight.signum() > 0 && nextWeight.compareTo(BigDecimal.ONE) < 0;
        if (!split) {
            Tier t = pfTier(pfBaseUncapped, norms);
            return PfOutcome.builder()
                    .base(t.base())
                    .capApplied(t.capApplied())
                    .employeePf(eligible && norms != null
                            ? RoundingPolicy.pf(percentOf(t.base(), t.employeePct())) : BigDecimal.ZERO)
                    .employerPf(eligible && norms != null ? employerPfAt(t, norms, epsExempt) : zeroEmployerPf())
                    .split(false)
                    .build();
        }

        final BigDecimal wNew = nextWeight;
        final BigDecimal wOld = BigDecimal.ONE.subtract(wNew);
        final Tier tOld = pfTier(pfBaseUncapped, norms);
        final Tier tNew = pfTier(pfBaseUncapped, nextNorms);
        final BigDecimal base = blend(wOld, tOld.base(), wNew, tNew.base());
        final boolean capApplied = tOld.capApplied() || tNew.capApplied();

        if (!eligible) {
            return PfOutcome.builder()
                    .base(base).capApplied(capApplied)
                    .employeePf(BigDecimal.ZERO)
                    .employerPf(zeroEmployerPf())
                    .split(true)
                    .build();
        }

        BigDecimal employeeRaw = blend(wOld, percentOf(tOld.base(), tOld.employeePct()),
                                       wNew, percentOf(tNew.base(), tNew.employeePct()));
        BigDecimal total12Raw  = blend(wOld, percentOf(tOld.base(), tOld.employerPct()),
                                       wNew, percentOf(tNew.base(), tNew.employerPct()));
        BigDecimal epsRaw      = epsExempt ? BigDecimal.ZERO : blend(wOld, percentOf(tOld.base(), norms.employerEps()).min(percentOf(tOld.base(), tOld.employerPct())),
                                       wNew, percentOf(tNew.base(), nextNorms.employerEps()).min(percentOf(tNew.base(), tNew.employerPct())));
        BigDecimal edliRaw     = blend(wOld, percentOf(tOld.base(), norms.edli()),
                                       wNew, percentOf(tNew.base(), nextNorms.edli()));
        BigDecimal adminRaw    = blend(wOld, percentOf(tOld.base(), norms.epfAdmin().add(norms.edliAdmin())),
                                       wNew, percentOf(tNew.base(), nextNorms.epfAdmin().add(nextNorms.edliAdmin())));

        BigDecimal total12 = RoundingPolicy.pf(total12Raw);
        BigDecimal eps     = RoundingPolicy.pf(epsRaw).min(total12);
        BigDecimal edli    = RoundingPolicy.money(edliRaw);
        BigDecimal admin   = RoundingPolicy.money(adminRaw);

        EmployerPf employer = EmployerPf.builder()
                .total12(total12)
                .eps(eps)
                .epf(total12.subtract(eps))      // RESIDUAL — see employerPf()
                .edli(edli)
                .admin(admin)
                .totalCost(total12.add(edli).add(admin))
                .build();

        return PfOutcome.builder()
                .base(base).capApplied(capApplied)
                .employeePf(RoundingPolicy.pf(employeeRaw))
                .employerPf(employer)
                .split(true)
                .build();
    }

    /** ESI for the month: base, whether the ceiling bit, the employee and employer amounts. */
    @Getter
    @Builder
    public static class EsiOutcome {
        private final BigDecimal base;
        private final boolean capApplied;
        private final BigDecimal employeeEsi;
        private final BigDecimal employerEsi;
        /** True when the month straddled an ESI norms change and the figures are a day-weighted blend. */
        private final boolean split;
        /** True when full-month ESI-eligible pay exceeds the ceiling and the above-ceiling rates are 0 / 0, so no ESI is due (non-split path). */
        private final boolean exemptAboveCeiling;
    }

    /**
     * ESI for the month. With no mid-month change this applies the tier the wage falls in.
     *
     * <p>When {@code nextNorms} takes effect part-way through the month, the amount payable under
     * each set of norms is worked out (each with its own tiers) and the two unrounded amounts are
     * blended by calendar days, then rounded up once, the same way ESI is rounded on the normal
     * path.</p>
     */
    public static EsiOutcome esi(BigDecimal esiBaseUncapped,
                                 BenefitNormsSnapshot norms,
                                 BenefitNormsSnapshot nextNorms,
                                 BigDecimal nextWeight,
                                 boolean eligible) {
        return esi(esiBaseUncapped, null, norms, nextNorms, nextWeight, eligible);
    }

    /**
     * True when the employee's full-month ESI-eligible pay is above the norms' ceiling, which selects
     * the above-ceiling tier. A null pay or a norms set without a ceiling never selects it.
     */
    public static boolean aboveEsiCeiling(BigDecimal contractedMonthlyBase, BenefitNormsSnapshot norms) {
        return contractedMonthlyBase != null && norms != null && norms.ceilingLimit() != null
                && norms.ceilingLimit().signum() > 0
                && contractedMonthlyBase.compareTo(norms.ceilingLimit()) > 0;
    }

    /**
     * ESI for the month, with the above-ceiling tier.
     *
     * @param contractedMonthlyBase the FULL-MONTH contracted ESI-eligible pay (daily rate x 26 for a
     *        daily worker), deliberately independent of attendance. When it exceeds a norms set's
     *        ceiling that set's above-ceiling rates apply. Null disables the tier (the ceiling is
     *        then only a cap on the base).
     */
    public static EsiOutcome esi(BigDecimal esiBaseUncapped,
                                 BigDecimal contractedMonthlyBase,
                                 BenefitNormsSnapshot norms,
                                 BenefitNormsSnapshot nextNorms,
                                 BigDecimal nextWeight,
                                 boolean eligible) {
        boolean split = norms != null && nextNorms != null && nextWeight != null
                && nextWeight.signum() > 0 && nextWeight.compareTo(BigDecimal.ONE) < 0;
        if (!split) {
            Tier t = esiTier(esiBaseUncapped, contractedMonthlyBase, norms);
            return EsiOutcome.builder()
                    .base(t.base())
                    .capApplied(t.capApplied())
                    .employeeEsi(eligible && norms != null
                            ? RoundingPolicy.esi(percentOf(t.base(), t.employeePct())) : BigDecimal.ZERO)
                    .employerEsi(eligible && norms != null
                            ? RoundingPolicy.esi(percentOf(t.base(), t.employerPct())) : BigDecimal.ZERO)
                    .split(false)
                    .exemptAboveCeiling(t.exempt())
                    .build();
        }

        final BigDecimal wNew = nextWeight;
        final BigDecimal wOld = BigDecimal.ONE.subtract(wNew);
        final Tier tOld = esiTier(esiBaseUncapped, contractedMonthlyBase, norms);
        final Tier tNew = esiTier(esiBaseUncapped, contractedMonthlyBase, nextNorms);
        final BigDecimal base = blend(wOld, tOld.base(), wNew, tNew.base());
        final boolean capApplied = tOld.capApplied() || tNew.capApplied();

        if (!eligible) {
            return EsiOutcome.builder().base(base).capApplied(capApplied)
                    .employeeEsi(BigDecimal.ZERO).employerEsi(BigDecimal.ZERO).split(true).build();
        }
        BigDecimal empRaw = blend(wOld, percentOf(tOld.base(), tOld.employeePct()),
                                  wNew, percentOf(tNew.base(), tNew.employeePct()));
        BigDecimal erRaw  = blend(wOld, percentOf(tOld.base(), tOld.employerPct()),
                                  wNew, percentOf(tNew.base(), tNew.employerPct()));
        return EsiOutcome.builder()
                .base(base).capApplied(capApplied)
                .employeeEsi(RoundingPolicy.esi(empRaw))
                .employerEsi(RoundingPolicy.esi(erRaw))
                .split(true)
                .build();
    }

    /** {@code wA × a + wB × b} at full intermediate precision. */
    private static BigDecimal blend(BigDecimal wA, BigDecimal a, BigDecimal wB, BigDecimal b) {
        return wA.multiply(a).add(wB.multiply(b))
                .setScale(RoundingPolicy.INTERMEDIATE_SCALE, RoundingMode.HALF_UP);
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
