package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterBranch;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MasterBranchRepository extends JpaRepository<MasterBranch, Integer> {

    Optional<MasterBranch> findByBranchCode(String branchCode);

    boolean existsByBranchCode(String branchCode);

    List<MasterBranch> findByCompanyCompanyId(Integer companyId);

    List<MasterBranch> findByCompanyCompanyIdAndIsActiveTrue(Integer companyId);

    List<MasterBranch> findByIsActiveTrue();

    @Query("SELECT b FROM MasterBranch b WHERE b.company.companyId = :companyId AND b.isHeadOffice = true")
    Optional<MasterBranch> findHeadOfficeByCompanyId(@Param("companyId") Integer companyId);

    @Query("SELECT b FROM MasterBranch b JOIN FETCH b.company WHERE b.branchId = :branchId")
    Optional<MasterBranch> findByIdWithCompany(@Param("branchId") Integer branchId);

    List<MasterBranch> findByBranchNameContainingIgnoreCase(String branchName);
    
    Optional<MasterBranch> findByBranchNameIgnoreCase(String branchName);
    
    @Query("SELECT b FROM MasterBranch b LEFT JOIN FETCH b.company c WHERE " +
           "(:isActive IS NULL OR b.isActive = :isActive) AND " +
           "(:searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(b.branchName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(b.branchCode) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(c.companyName) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<MasterBranch> searchBranches(@Param("searchTerm") String searchTerm, @Param("isActive") Boolean isActive, Pageable pageable);

    /**
     * Count active employees assigned to this branch.
     * Used for deactivation validation.
     */
    @Query("SELECT COUNT(j) FROM EmpJobDetail j WHERE j.branch.branchId = :branchId")
    long countEmployeesByBranch(@Param("branchId") Integer branchId);
    
    /**
     * Check if a branch name already exists for a given company (case-insensitive).
     * Used for duplicate validation during branch creation.
     */
    @Query("SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END FROM MasterBranch b " +
           "WHERE b.company.companyId = :companyId " +
           "AND LOWER(TRIM(b.branchName)) = LOWER(TRIM(:branchName))")
    boolean existsByCompanyIdAndBranchNameIgnoreCase(
        @Param("companyId") Integer companyId, 
        @Param("branchName") String branchName
    );
    
    /**
     * Check if a branch name already exists for a given company, excluding a specific branch ID.
     * Used for duplicate validation during branch update.
     */
    @Query("SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END FROM MasterBranch b " +
           "WHERE b.company.companyId = :companyId " +
           "AND LOWER(TRIM(b.branchName)) = LOWER(TRIM(:branchName)) " +
           "AND b.branchId != :branchId")
    boolean existsByCompanyIdAndBranchNameIgnoreCaseExcludingId(
        @Param("companyId") Integer companyId, 
        @Param("branchName") String branchName,
        @Param("branchId") Integer branchId
    );
}
