package com.jeevantech.payroll.service.salary.engine;

import java.math.BigDecimal;

/**
 * One line of an employee's contracted salary structure — BASIC, DA, HRA, WA, SI and so on — plus
 * the two flags that decide whether it counts towards PF and ESI.
 *
 * <p><b>The flags are the whole point of this class.</b> A statutory base can never be derived from
 * "gross": it is the sum of the components whose corresponding flag is on. In the reference
 * configuration:</p>
 *
 * <pre>
 *   component            pf     esi    why
 *   -----------------------------------------------------------------------------
 *   BASIC                true   true
 *   DA                   true   true
 *   HRA                  false  true
 *   WA  (Washing Allow.) false  false  excluded from wages under the ESI Act
 *   SI  (Special Incent.) false  true
 * </pre>
 *
 * <p>So on the golden STAFF example: PF base = BASIC + DA = 12,161.29, while
 * ESI base = BASIC + DA + HRA + SI = 17,774.19. Washing Allowance sits in the gross (₹935.48) but
 * in <em>neither</em> base. If the engine ever computed a base from the gross, both figures would
 * be wrong and the error would look plausible.</p>
 *
 * <p><b>Never match a component by its English name.</b> The flags come from
 * {@code master_variable.pf} and {@code master_variable.esi}. Matching on {@code "Basic"} — which
 * the old engine did — means renaming a master variable silently zeroes a statutory base, and
 * nothing fails loudly.</p>
 *
 * @param variableId        {@code master_variable.id}; the stable identity of this component
 * @param name              human-readable label, for the payslip only — never for logic
 * @param contractedAmount  the full-month amount (MONTHLY) or the per-day amount (DAILY)
 * @param pfApplicable      {@code master_variable.pf} — does this join the PF base?
 * @param esiApplicable     {@code master_variable.esi} — does this join the ESI base?
 */
public record PayComponent(
        Integer variableId,
        String name,
        BigDecimal contractedAmount,
        boolean pfApplicable,
        boolean esiApplicable
) {
    public PayComponent {
        if (contractedAmount == null) contractedAmount = BigDecimal.ZERO;
    }

    /** Convenience for tests and fixtures. */
    public static PayComponent of(String name, String amount, boolean pf, boolean esi) {
        return new PayComponent(null, name, new BigDecimal(amount), pf, esi);
    }
}
