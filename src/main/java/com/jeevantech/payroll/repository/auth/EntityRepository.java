package com.jeevantech.payroll.repository.auth;

import com.jeevantech.payroll.entity.auth.AuthEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface EntityRepository extends JpaRepository<AuthEntity, Integer> {
    
    Optional<AuthEntity> findByEntityCode(String entityCode);
    
    boolean existsByEntityCode(String entityCode);
    
    @Query("SELECT e FROM AuthEntity e WHERE " +
           "(:searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(e.entityCode) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(e.entityName) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<AuthEntity> searchEntities(@Param("searchTerm") String searchTerm, Pageable pageable);
}
