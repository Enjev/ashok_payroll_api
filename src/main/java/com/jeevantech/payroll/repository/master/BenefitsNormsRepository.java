package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.BenefitsNorms;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Repository for BenefitsNorms Entity
 * 
 * Handles database operations for Benefits Norms master data including:
 * - CRUD operations
 * - Search and filtering
 * - Active record queries
 */
@Repository
public interface BenefitsNormsRepository extends JpaRepository<BenefitsNorms, Long> {

    /**
     * Find benefits norms by benefit name (case-insensitive)
     */
    @Query("SELECT bn FROM BenefitsNorms bn WHERE LOWER(bn.benefitName) = LOWER(:benefitName)")
    Optional<BenefitsNorms> findByBenefitNameIgnoreCase(@Param("benefitName") String benefitName);

    /**
     * Check if benefits norms with same name exists (case-insensitive)
     * Used for CREATE validation
     */
    @Query("SELECT CASE WHEN COUNT(bn) > 0 THEN true ELSE false END FROM BenefitsNorms bn " +
           "WHERE LOWER(bn.benefitName) = LOWER(:benefitName)")
    boolean existsByBenefitNameIgnoreCase(@Param("benefitName") String benefitName);

    /**
     * Check if benefits norms with same name exists excluding current record (case-insensitive)
     * Used for UPDATE validation
     */
    @Query("SELECT CASE WHEN COUNT(bn) > 0 THEN true ELSE false END FROM BenefitsNorms bn " +
           "WHERE LOWER(bn.benefitName) = LOWER(:benefitName) AND bn.id != :excludeId")
    boolean existsByBenefitNameIgnoreCaseExcludingId(
            @Param("benefitName") String benefitName,
            @Param("excludeId") Long excludeId
    );

    /**
     * Get currently active benefits norms (status = 1)
     * Ordered by effective date descending to get most recent first
     */
    @Query("SELECT bn FROM BenefitsNorms bn WHERE bn.status = 1 " +
           "ORDER BY bn.effectiveFrom DESC")
    List<BenefitsNorms> findAllActive();

    /**
     * Get the most recent active benefits norms record
     */
    @Query("SELECT bn FROM BenefitsNorms bn WHERE bn.status = 1 " +
           "ORDER BY bn.effectiveFrom DESC LIMIT 1")
    Optional<BenefitsNorms> findCurrentActive();

    /**
     * Find benefits norms effective on or before a specific date
     */
    @Query("SELECT bn FROM BenefitsNorms bn WHERE bn.status = 1 AND bn.effectiveFrom <= :date " +
           "ORDER BY bn.effectiveFrom DESC")
    List<BenefitsNorms> findActiveByDate(@Param("date") LocalDate date);

    /**
     * Search benefits norms with pagination
     */
    @Query("SELECT bn FROM BenefitsNorms bn " +
           "WHERE (:searchTerm IS NULL OR :searchTerm = '' OR " +
           "       LOWER(bn.benefitName) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<BenefitsNorms> searchBenefitsNorms(
            @Param("searchTerm") String searchTerm,
            Pageable pageable
    );

    /**
     * Find all benefits norms with pagination
     */
    Page<BenefitsNorms> findAll(Pageable pageable);

    // ═════════════════════════════════════════════════════════════════════════
    //  EFFECTIVE-DATED LOOKUP — use this from the salary engine, not findAllActive()
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * The norms for one benefit that were in force on {@code asOf} — the latest row whose
     * {@code effectiveFrom} is on or before that date.
     *
     * <p><b>Why this exists and why {@link #findAllActive()} must not be used for payroll:</b>
     * {@code findAllActive()} returns every active row ordered by effective date and the caller
     * picks the first match by name, which is "whatever is latest" regardless of the pay month. That
     * is wrong for any retro or arrears run — it silently applies today's rates to an earlier month.
     * It was also unnoticeable while {@code benefit_name} was UNIQUE, because only one row per
     * benefit could exist at all.</p>
     *
     * <p>The real reference data makes the problem concrete: ESI is effective 01/07/2019 and PF
     * 01/08/2020. Those are independent timelines, so a single "latest active" lookup cannot serve
     * both correctly even today.</p>
     *
     * @param benefitName "PF" or "ESI" (case-insensitive)
     * @param asOf        the first day of the pay month being computed
     */
    @Query("SELECT bn FROM BenefitsNorms bn "
         + "WHERE LOWER(bn.benefitName) = LOWER(:benefitName) "
         + "  AND bn.status = 1 "
         + "  AND bn.effectiveFrom <= :asOf "
         + "ORDER BY bn.effectiveFrom DESC")
    List<BenefitsNorms> findEffectiveFor(@Param("benefitName") String benefitName,
                                         @Param("asOf") LocalDate asOf);
}
