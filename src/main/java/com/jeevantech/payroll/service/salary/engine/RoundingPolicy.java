package com.jeevantech.payroll.service.salary.engine;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The three rounding rules the payroll formula uses, named so nobody has to guess.
 *
 * <p>These are <strong>not</strong> interchangeable and they are not a style preference:</p>
 * <ul>
 *   <li><b>PF</b> rounds to the nearest whole rupee ({@code HALF_UP}). This is Excel's
 *       {@code ROUND(x, 0)}, which the business team's spreadsheet uses for every PF line.</li>
 *   <li><b>ESI</b> always rounds <b>UP</b> to the next whole rupee ({@code CEILING}) —
 *       <em>even for one paise</em>. This is Excel's {@code CEILING(x, 1)} and mirrors ESIC's own
 *       rule. Using HALF_UP here would systematically under-report: on the golden STAFF example it
 *       gives 133 where the correct answer is 134.</li>
 *   <li><b>NET</b> rounds to the nearest whole rupee, applied <em>once</em>, after every component
 *       and deduction has been summed.</li>
 * </ul>
 *
 * <p>Intermediate arithmetic (proration factors, per-component earned amounts, statutory bases)
 * stays at full precision — {@link #INTERMEDIATE_SCALE} decimal places — and is never rounded.
 * Only the values below cross a rounding boundary.</p>
 *
 * @see <a href="file:../../../../../../../../../SALARY_ENGINE_GAP_ANALYSIS_AND_PLAN.md">the plan, §2 Steps 7–10</a>
 */
public final class RoundingPolicy {

    private RoundingPolicy() { }

    /**
     * Decimal places kept on intermediates (proration factor, per-component earned amounts,
     * uncapped bases). Six is enough that a 5,000-employee run accumulates no visible drift while
     * staying cheap.
     */
    public static final int INTERMEDIATE_SCALE = 6;

    /** Decimal places for display/persistence of money that is not a statutory whole-rupee figure. */
    public static final int MONEY_SCALE = 2;

    /** PF contributions: nearest whole rupee. Excel {@code ROUND(x, 0)}. */
    public static BigDecimal pf(BigDecimal raw) {
        return raw.setScale(0, RoundingMode.HALF_UP);
    }

    /**
     * ESI contributions: always UP to the next whole rupee, even for one paise.
     * Excel {@code CEILING(x, 1)}.
     */
    public static BigDecimal esi(BigDecimal raw) {
        return raw.setScale(0, RoundingMode.CEILING);
    }

    /** Net pay: nearest whole rupee, applied once at the very end. */
    public static BigDecimal net(BigDecimal raw) {
        return raw.setScale(0, RoundingMode.HALF_UP);
    }

    /** Money for display or persistence (gross, per-component earned amounts, bases). */
    public static BigDecimal money(BigDecimal raw) {
        return raw.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    /** An intermediate that must keep precision — never a value the user sees. */
    public static BigDecimal intermediate(BigDecimal raw) {
        return raw.setScale(INTERMEDIATE_SCALE, RoundingMode.HALF_UP);
    }
}
