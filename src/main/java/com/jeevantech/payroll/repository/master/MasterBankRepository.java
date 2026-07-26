package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterBank;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MasterBankRepository extends JpaRepository<MasterBank, Integer> {

    Optional<MasterBank> findByBankNameIgnoreCase(String bankName);

    boolean existsByBankNameIgnoreCase(String bankName);

    @Query("SELECT b FROM MasterBank b WHERE b.isActive = true ORDER BY b.bankName")
    List<MasterBank> findAllActive();

    @Query("SELECT b FROM MasterBank b WHERE b.isActive = true AND LOWER(b.bankName) LIKE LOWER(CONCAT('%', :search, '%')) ORDER BY b.bankName")
    Page<MasterBank> searchBanks(@Param("search") String search, Pageable pageable);

    @Query("SELECT CASE WHEN COUNT(b) > 0 THEN true ELSE false END FROM MasterBank b WHERE LOWER(b.bankName) = LOWER(:bankName) AND b.bankId != :excludeId")
    boolean existsByBankNameIgnoreCaseExcludingId(@Param("bankName") String bankName, @Param("excludeId") Integer excludeId);

    @Query("SELECT b FROM MasterBank b LEFT JOIN FETCH b.branches WHERE b.bankId = :bankId")
    Optional<MasterBank> findByIdWithBranches(@Param("bankId") Integer bankId);

    @Query("SELECT COUNT(br) FROM MasterBankBranch br WHERE br.bank.bankId = :bankId")
    long countBranchesByBankId(@Param("bankId") Integer bankId);

    @Query("SELECT b FROM MasterBank b ORDER BY b.bankName")
    List<MasterBank> findAllOrderByBankName();
}
