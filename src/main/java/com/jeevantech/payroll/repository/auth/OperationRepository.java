package com.jeevantech.payroll.repository.auth;

import com.jeevantech.payroll.entity.auth.AuthOperation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface OperationRepository extends JpaRepository<AuthOperation, Integer> {
    
    Optional<AuthOperation> findByOperationName(String operationName);
    
    boolean existsByOperationName(String operationName);
    
    @Query("SELECT o FROM AuthOperation o WHERE " +
           "(:searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(o.operationName) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<AuthOperation> searchOperations(@Param("searchTerm") String searchTerm, Pageable pageable);
}

