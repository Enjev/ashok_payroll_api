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
}
