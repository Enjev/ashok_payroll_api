package com.jeevantech.payroll.service.salary.engine;

import com.jeevantech.payroll.entity.master.BenefitsNorms;
import com.jeevantech.payroll.repository.master.BenefitsNormsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Resolves the PF and ESI norms that applied to a given pay month, and converts them into the pure
 * {@link BenefitNormsSnapshot} the formula consumes.
 *
 * <p>This is the one place in the engine's neighbourhood that touches a repository. Keeping it
 * separate is what lets {@link SalaryFormula} stay pure and testable.</p>
 *
 * <h2>Why "effective as of the pay month" rather than "latest active"</h2>
 * <p>The previous engine called {@code findAllActive()} and filtered by name, which returns whatever
 * is newest regardless of which month is being paid. For a current-month run that happens to be
 * right; for a retro or arrears run it silently applies today's rates to an earlier period. The
 * defect was invisible because {@code benefit_name} was UNIQUE, so only one row per benefit could
 * ever exist — {@code effective_from} was decorative.</p>
 *
 * <p>The real reference data shows why this matters even without a future rate change: ESI is
 * effective 01/07/2019 and PF 01/08/2020. Two independent timelines, one shared lookup.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BenefitNormsResolver {

    public static final String PF  = "PF";
    public static final String ESI = "ESI";

    private final BenefitsNormsRepository benefitsNormsRepository;

    /**
     * The norms in force for {@code benefitName} on the first day of the pay month.
     *
     * @return empty when nothing is configured for that benefit as of that date. The caller must
     *         treat that as a hard configuration error, not as "no contribution" — a missing norms
     *         row silently zeroing a statutory deduction is exactly the failure mode to avoid.
     */
    public Optional<BenefitNormsSnapshot> resolve(String benefitName, LocalDate payMonthStart) {
        List<BenefitsNorms> candidates = benefitsNormsRepository.findEffectiveFor(benefitName, payMonthStart);
        if (candidates.isEmpty()) {
            log.warn("No active '{}' benefit norms effective on or before {} — payroll cannot compute "
                     + "this statutory component. Configure it in Payroll Settings > Benefits Norms.",
                     benefitName, payMonthStart);
            return Optional.empty();
        }
        // The query orders by effectiveFrom DESC, so the first row is the one in force.
        BenefitsNorms n = candidates.get(0);
        if (candidates.size() > 1) {
            log.debug("Resolved '{}' norms effective {} for pay month starting {} ({} historical row(s) ignored).",
                      benefitName, n.getEffectiveFrom(), payMonthStart, candidates.size() - 1);
        }
        return Optional.of(toSnapshot(n));
    }

    /** Convenience for the two benefits the engine needs. */
    public Optional<BenefitNormsSnapshot> pf(LocalDate payMonthStart)  { return resolve(PF,  payMonthStart); }
    public Optional<BenefitNormsSnapshot> esi(LocalDate payMonthStart) { return resolve(ESI, payMonthStart); }

    /** JPA entity to pure snapshot, so the formula never sees Hibernate. */
    public static BenefitNormsSnapshot toSnapshot(BenefitsNorms n) {
        return new BenefitNormsSnapshot(
                n.getBenefitName(),
                n.getMinimumLimit(),
                n.getCeilingLimit(),
                n.getEmployeeContribution(),
                n.getEmployerContribution(),
                n.getEmployerEPS(),
                n.getEpfAdmin(),
                n.getEdli(),
                n.getEdliAdmin(),
                n.getEffectiveFrom(),
                n.getBelowMinEmployee(),
                n.getBelowMinEmployer(),
                n.getAboveCeilingEmployee(),
                n.getAboveCeilingEmployer(),
                n.getAboveCeilingBase());
    }
}
