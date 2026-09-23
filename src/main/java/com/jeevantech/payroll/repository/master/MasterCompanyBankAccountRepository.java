package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterCompanyBankAccount;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MasterCompanyBankAccountRepository extends JpaRepository<MasterCompanyBankAccount, Integer> {

    List<MasterCompanyBankAccount> findByCompanyCompanyId(Integer companyId);

    List<MasterCompanyBankAccount> findByCompanyCompanyIdAndIsActiveTrue(Integer companyId);

    boolean existsByCompanyCompanyIdAndAccountNumber(Integer companyId, String accountNumber);

    boolean existsByCompanyCompanyIdAndAccountNumberAndBankAccountIdNot(Integer companyId, String accountNumber, Integer bankAccountId);

    @Query("SELECT b FROM MasterCompanyBankAccount b JOIN FETCH b.company WHERE b.bankAccountId = :bankAccountId")
    Optional<MasterCompanyBankAccount> findByIdWithCompany(@Param("bankAccountId") Integer bankAccountId);

    @Query("SELECT b FROM MasterCompanyBankAccount b JOIN FETCH b.company WHERE b.company.companyId = :companyId ORDER BY b.bankAccountId DESC")
    List<MasterCompanyBankAccount> findByCompanyIdWithCompany(@Param("companyId") Integer companyId);

    @Query("SELECT b FROM MasterCompanyBankAccount b JOIN FETCH b.company WHERE b.company.companyId = :companyId AND b.isActive = true ORDER BY b.bankAccountId DESC")
    List<MasterCompanyBankAccount> findActiveByCompanyIdWithCompany(@Param("companyId") Integer companyId);

    @Query("SELECT b FROM MasterCompanyBankAccount b JOIN FETCH b.company c WHERE " +
           "b.company.companyId = :companyId AND " +
           "(:searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(b.bankName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(b.accountNumber) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(b.ifscCode) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(b.city) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(b.accountType) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(b.accountPurpose) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<MasterCompanyBankAccount> searchByCompany(@Param("companyId") Integer companyId, @Param("searchTerm") String searchTerm, Pageable pageable);
}