package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MasterCommonLookupRepository extends JpaRepository<MasterCommonLookup, Integer> {

    List<MasterCommonLookup> findByCategoryCode(String categoryCode);

    List<MasterCommonLookup> findByCategoryCodeAndIsActive(String categoryCode, Boolean isActive);

    Optional<MasterCommonLookup> findByLookupIdAndIsActive(Integer lookupId, Boolean isActive);

    @Query("SELECT m FROM MasterCommonLookup m WHERE m.categoryCode = :categoryCode AND m.lookupValue = :lookupValue")
    Optional<MasterCommonLookup> findByCategoryAndValue(
        @Param("categoryCode") String categoryCode,
        @Param("lookupValue") String lookupValue
    );
    
    @Query("SELECT m FROM MasterCommonLookup m WHERE m.categoryCode = :categoryCode AND LOWER(m.lookupValue) = LOWER(:lookupValue)")
    Optional<MasterCommonLookup> findByCategoryCodeAndLookupValue(
        @Param("categoryCode") String categoryCode,
        @Param("lookupValue") String lookupValue
    );

    // ===== Duplicate Check Methods =====
    
    /**
     * Check if a lookup value exists in the same category (case-insensitive)
     * Used for CREATE validation
     */
    @Query("SELECT CASE WHEN COUNT(m) > 0 THEN true ELSE false END FROM MasterCommonLookup m " +
           "WHERE m.categoryCode = :categoryCode AND LOWER(m.lookupValue) = LOWER(:lookupValue)")
    boolean existsByCategoryCodeAndLookupValueIgnoreCase(
        @Param("categoryCode") String categoryCode,
        @Param("lookupValue") String lookupValue
    );

    /**
     * Check if a lookup value exists in the same category excluding current record (case-insensitive)
     * Used for UPDATE validation
     */
    @Query("SELECT CASE WHEN COUNT(m) > 0 THEN true ELSE false END FROM MasterCommonLookup m " +
           "WHERE m.categoryCode = :categoryCode AND LOWER(m.lookupValue) = LOWER(:lookupValue) " +
           "AND m.lookupId != :excludeId")
    boolean existsByCategoryCodeAndLookupValueIgnoreCaseExcludingId(
        @Param("categoryCode") String categoryCode,
        @Param("lookupValue") String lookupValue,
        @Param("excludeId") Integer excludeId
    );

    /**
     * Count employees using this lookup value in job details.
     * Check department, division, designation, category fields.
     * Used for deactivation validation.
     */
    @Query("SELECT COUNT(j) FROM EmpJobDetail j WHERE " +
           "j.department.lookupId = :lookupId OR " +
           "j.division.lookupId = :lookupId OR " +
           "j.designation.lookupId = :lookupId OR " +
           "j.category.lookupId = :lookupId OR " +
           "j.accommodation.lookupId = :lookupId")
    long countEmployeesByLookup(@Param("lookupId") Integer lookupId);

    /**
     * Count employees using this lookup value in employee master.
     * Check nationality, mother tongue, etc.
     * Used for deactivation validation.
     */
    @Query("SELECT COUNT(e) FROM EmpMaster e WHERE " +
           "e.nationality.lookupId = :lookupId OR " +
           "e.motherTongue.lookupId = :lookupId")
    long countEmployeesMasterByLookup(@Param("lookupId") Integer lookupId);
    
    /**
     * Count employees using this lookup value in KYC details.
     * Used for deactivation validation.
     */
    @Query("SELECT COUNT(k) FROM EmpKycDetail k WHERE k.kycType.lookupId = :lookupId")
    long countEmployeesKycByLookup(@Param("lookupId") Integer lookupId);
    
    /**
     * Search lookups by category with case-insensitive search on lookup value.
     */
    @Query("SELECT m FROM MasterCommonLookup m " +
           "WHERE m.categoryCode = :categoryCode " +
           "AND (:searchTerm IS NULL OR :searchTerm = '' OR " +
           "     LOWER(m.lookupValue) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<MasterCommonLookup> searchLookupsByCategory(
        @Param("categoryCode") String categoryCode,
        @Param("searchTerm") String searchTerm,
        Pageable pageable
    );
}

