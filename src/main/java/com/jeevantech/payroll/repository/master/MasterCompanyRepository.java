package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterCompany;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MasterCompanyRepository extends JpaRepository<MasterCompany, Integer> {

    Optional<MasterCompany> findByCompanyCode(String companyCode);

    boolean existsByCompanyCode(String companyCode);

    List<MasterCompany> findByIsActiveTrue();

    List<MasterCompany> findByCompanyNameContainingIgnoreCase(String companyName);
    
    @Query("SELECT c FROM MasterCompany c WHERE " +
           "(:isActive IS NULL OR c.isActive = :isActive) AND " +
           "(:searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(c.companyName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(c.companyCode) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<MasterCompany> searchCompanies(@Param("searchTerm") String searchTerm, @Param("isActive") Boolean isActive, Pageable pageable);

    /**
     * Count active branches for this company.
     * Used for deactivation validation.
     */
    @Query("SELECT COUNT(b) FROM MasterBranch b WHERE b.company.companyId = :companyId")
    long countBranchesByCompany(@Param("companyId") Integer companyId);
}
