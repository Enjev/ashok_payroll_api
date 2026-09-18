package com.jeevantech.payroll.service.salary.engine;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * An immutable copy of one row of {@code master_benefits_norms} — PF or ESI — as it applied to the
 * pay month being computed. A plain record so the formula stays free of JPA.
 *
 * <h2>Reference values (what gets seeded)</h2>
 * <pre>
 *  benefit  minLimit  ceiling  employee  employer  EPS    epfAdmin  edli  edliAdmin  w.e.f.
 *  -----------------------------------------------------------------------------------------------
 *  ESI        2600     21000     0.75      3.25     0       0        0      0        01/07/2019
 *  PF            0     15000    12.00      3.67     8.33    0.5      0.5    0        01/08/2020
 * </pre>
 *
 * <p>Three things follow from that table and they all matter:</p>
 * <ol>
 *   <li><b>PF has no floor</b> ({@code minimumLimit = 0}), so the old engine's
 *       "PF applies only if basic ≥ minimumLimit" gate was dead logic and has been removed.</li>
 *   <li><b>ESI's EPS / epfAdmin / edli / edliAdmin are all zero</b> — they are PF-only fields.
 *       Never apply the PF five-field summation to ESI; ESI's employer cost is
 *       {@code employerContribution} (3.25%) alone.</li>
 *   <li><b>The two benefits carry different effective dates</b> (2019 vs 2020). A single
 *       "latest active norms" lookup therefore cannot serve both correctly <em>today</em>, not
 *       merely after some future rate change. Norms must be selected per benefit by the latest
 *       {@code effectiveFrom} on or before the pay month.</li>
 * </ol>
 *
 * <h2>The ceiling is a flat cap on the base</h2>
 * <p>Confirmed by the business, with a worked example: a daily worker whose monthly ESI base
 * accumulates to about ₹22,000 contributes on ₹21,000. So:</p>
 * <ul>
 *   <li>There is <b>no eligibility test</b>. Every employee has PF and ESI calculated; the ceiling
 *       only limits how much of the base is contributory.</li>
 *   <li>The cap is applied <b>after</b> proration, to the earned base.</li>
 *   <li>The cap is <b>not prorated</b> — "the max the employee can get".</li>
 * </ul>
 * <p><b>Compliance note, recorded deliberately:</b> under the ESI Act the ₹21,000 figure is an
 * <em>eligibility threshold</em> — an employee above it leaves ESI coverage for the contribution
 * period rather than contributing on a capped base. PF's ₹15,000 genuinely is a base cap, so PF here
 * is standard. The base-cap treatment of ESI was raised twice and reaffirmed twice with a worked
 * example, so it is implemented as specified. This note exists so the choice is traceable if ESIC
 * ever queries a filing.</p>
 *
 * @param benefitName          "PF" or "ESI"
 * @param minimumLimit         PF: 0 (unused). ESI: 2,600 — <b>currently NOT applied, see TODO(R12)</b>
 * @param ceilingLimit         flat cap on the earned contributory base
 * @param employeeContribution % deducted from the employee (PF 12, ESI 0.75)
 * @param employerContribution % the employer pays. For PF this is the EPF share (3.67) and is
 *                             normally <em>derived as a residual</em>, not used directly — see
 *                             {@link StatutoryCalculator}. For ESI it is the whole employer cost (3.25).
 * @param employerEps          PF only: 8.33. Zero for ESI.
 * @param epfAdmin             PF only: 0.5. Company cost, never deducted.
 * @param edli                 PF only: 0.5. Company cost, never deducted.
 * @param edliAdmin            PF only: 0 in the reference data. Company cost, never deducted.
 * @param effectiveFrom        the date this row became applicable
 */
public record BenefitNormsSnapshot(
        String benefitName,
        BigDecimal minimumLimit,
        BigDecimal ceilingLimit,
        BigDecimal employeeContribution,
        BigDecimal employerContribution,
        BigDecimal employerEps,
        BigDecimal epfAdmin,
        BigDecimal edli,
        BigDecimal edliAdmin,
        LocalDate effectiveFrom
) {
    public BenefitNormsSnapshot {
        minimumLimit         = nz(minimumLimit);
        ceilingLimit         = nz(ceilingLimit);
        employeeContribution = nz(employeeContribution);
        employerContribution = nz(employerContribution);
        employerEps          = nz(employerEps);
        epfAdmin             = nz(epfAdmin);
        edli                 = nz(edli);
        edliAdmin            = nz(edliAdmin);
    }

    /** True when a positive ceiling is configured and therefore caps the base. */
    public boolean hasCeiling() {
        return ceilingLimit.signum() > 0;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
