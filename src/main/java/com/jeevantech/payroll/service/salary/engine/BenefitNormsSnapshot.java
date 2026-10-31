package com.jeevantech.payroll.service.salary.engine;

import com.jeevantech.payroll.entity.master.AboveCeilingBase;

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
 * <h2>Three tiers, all configured in the master</h2>
 * <p>The wage falls into one of three tiers and each carries its own Employee % and Employer %:</p>
 * <ul>
 *   <li><b>Below the minimum limit</b> - {@code belowMin*}. ESI: the employer bears both shares
 *       (employee 0, employer = employee + employer %).</li>
 *   <li><b>Within the limits</b> - {@code employeeContribution} and
 *       {@code employerContribution + employerEps}.</li>
 *   <li><b>Above the ceiling limit</b> - {@code aboveCeiling*}, applied to the ceiling amount or to
 *       the actual wage as {@code aboveCeilingBase} says. PF: the same rates on the ceiling. ESI:
 *       0 / 0, so nobody pays.</li>
 * </ul>
 * <p>"Employer %" is always the <em>total</em> employer share (PF: EPF + EPS). EPS stays
 * {@code employerEps} of the base and EPF is the residual.</p>
 *
 * <p>Any tier field left null falls back to the defaults above, so a snapshot built from the ten
 * basic fields behaves like the reference data.</p>
 *
 * @param benefitName          "PF" or "ESI"
 * @param minimumLimit         wage below this uses the below-minimum rates (0 disables the tier)
 * @param ceilingLimit         wage above this uses the above-ceiling rates (0 disables the tier)
 * @param employeeContribution % deducted from the employee within the limits (PF 12, ESI 0.75)
 * @param employerContribution % the employer pays within the limits. PF: the EPF share (3.67);
 *                             ESI: the whole employer cost (3.25).
 * @param employerEps          PF only: 8.33. Zero for ESI.
 * @param epfAdmin             PF only: 0.5. Company cost, never deducted.
 * @param edli                 PF only: 0.5. Company cost, never deducted.
 * @param edliAdmin            PF only: 0 in the reference data. Company cost, never deducted.
 * @param effectiveFrom        the date this row became applicable
 * @param belowMinEmployee     employee % below the minimum limit
 * @param belowMinEmployer     total employer % below the minimum limit
 * @param aboveCeilingEmployee employee % above the ceiling limit
 * @param aboveCeilingEmployer total employer % above the ceiling limit
 * @param aboveCeilingBase     wage the above-ceiling rates apply to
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
        LocalDate effectiveFrom,
        BigDecimal belowMinEmployee,
        BigDecimal belowMinEmployer,
        BigDecimal aboveCeilingEmployee,
        BigDecimal aboveCeilingEmployer,
        AboveCeilingBase aboveCeilingBase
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

        final boolean esi = "ESI".equalsIgnoreCase(benefitName);
        final BigDecimal withinEmployer = employerContribution.add(employerEps);
        if (belowMinEmployee == null) belowMinEmployee = BigDecimal.ZERO;
        if (belowMinEmployer == null) belowMinEmployer = employeeContribution.add(withinEmployer);
        if (aboveCeilingEmployee == null) aboveCeilingEmployee = esi ? BigDecimal.ZERO : employeeContribution;
        if (aboveCeilingEmployer == null) aboveCeilingEmployer = esi ? BigDecimal.ZERO : withinEmployer;
        if (aboveCeilingBase == null) aboveCeilingBase = esi ? AboveCeilingBase.ACTUAL : AboveCeilingBase.CEILING;
    }

    /** The reference-data shape: tier fields derived from the basic ten. */
    public BenefitNormsSnapshot(String benefitName, BigDecimal minimumLimit, BigDecimal ceilingLimit,
                                BigDecimal employeeContribution, BigDecimal employerContribution,
                                BigDecimal employerEps, BigDecimal epfAdmin, BigDecimal edli,
                                BigDecimal edliAdmin, LocalDate effectiveFrom) {
        this(benefitName, minimumLimit, ceilingLimit, employeeContribution, employerContribution,
             employerEps, epfAdmin, edli, edliAdmin, effectiveFrom, null, null, null, null, null);
    }

    /** Total employer % within the limits: PF is EPF + EPS, ESI is just the employer share. */
    public BigDecimal withinEmployerTotal() {
        return employerContribution.add(employerEps);
    }

    /** True when a positive ceiling is configured and therefore caps the base. */
    public boolean hasCeiling() {
        return ceilingLimit.signum() > 0;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}
