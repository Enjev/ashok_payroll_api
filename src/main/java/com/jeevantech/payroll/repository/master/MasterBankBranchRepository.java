package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterBankBranch;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MasterBankBranchRepository extends JpaRepository<MasterBankBranch, Integer> {

    Optional<MasterBankBranch> findByIfscCode(String ifscCode);

    boolean existsByIfscCode(String ifscCode);

    @Query("SELECT CASE WHEN COUNT(r) > 0 THEN true ELSE false END FROM MasterBankBranch r WHERE r.ifscCode = :ifscCode AND r.branchId != :excludeId")
    boolean existsByIfscCodeExcludingId(@Param("ifscCode") String ifscCode, @Param("excludeId") Integer excludeId);

    @Query("SELECT r FROM MasterBankBranch r JOIN FETCH r.bank WHERE r.bank.bankId = :bankId AND r.isActive = true ORDER BY r.branchName")
    List<MasterBankBranch> findByBankId(@Param("bankId") Integer bankId);

    @Query("SELECT r FROM MasterBankBranch r JOIN FETCH r.bank WHERE r.bank.bankId = :bankId AND r.isActive = true AND LOWER(r.branchName) LIKE LOWER(CONCAT('%', :search, '%')) ORDER BY r.branchName")
    Page<MasterBankBranch> searchByBankId(@Param("bankId") Integer bankId, @Param("search") String search,
            Pageable pageable);

    @Query("SELECT r FROM MasterBankBranch r JOIN FETCH r.bank WHERE r.isActive = true ORDER BY r.bank.bankName, r.branchName")
    List<MasterBankBranch> findAllActiveWithBank();

    @Query("SELECT r FROM MasterBankBranch r JOIN FETCH r.bank WHERE " +
            "LOWER(r.branchName) LIKE LOWER(CONCAT('%', :search, '%')) OR " +
            "LOWER(r.ifscCode) LIKE LOWER(CONCAT('%', :search, '%')) OR " +
            "LOWER(r.bank.bankName) LIKE LOWER(CONCAT('%', :search, '%'))")
    Page<MasterBankBranch> searchBranches(@Param("search") String search, Pageable pageable);

    @Query("SELECT CASE WHEN COUNT(r) > 0 THEN true ELSE false END FROM MasterBankBranch r WHERE r.bank.bankId = :bankId AND LOWER(r.branchName) = LOWER(:branchName)")
    boolean existsByBankIdAndBranchNameIgnoreCase(@Param("bankId") Integer bankId,
            @Param("branchName") String branchName);

    @Query("SELECT CASE WHEN COUNT(r) > 0 THEN true ELSE false END FROM MasterBankBranch r WHERE r.bank.bankId = :bankId AND LOWER(r.branchName) = LOWER(:branchName) AND r.branchId != :excludeId")
    boolean existsByBankIdAndBranchNameIgnoreCaseExcludingId(@Param("bankId") Integer bankId,
            @Param("branchName") String branchName, @Param("excludeId") Integer excludeId);

    @Query("SELECT DISTINCT r.bank.bankName FROM MasterBankBranch r WHERE r.isActive = true ORDER BY r.bank.bankName")
    List<String> findDistinctBankNames();

    @Query("SELECT r FROM MasterBankBranch r JOIN FETCH r.bank WHERE r.isActive = true")
    List<MasterBankBranch> findAllActive();
}