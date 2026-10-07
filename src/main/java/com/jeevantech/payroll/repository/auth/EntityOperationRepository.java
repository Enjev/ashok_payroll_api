package com.jeevantech.payroll.repository.auth;

import com.jeevantech.payroll.entity.auth.AuthEntityOperation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface EntityOperationRepository extends JpaRepository<AuthEntityOperation, Integer> {

    @EntityGraph(attributePaths = {"entity", "operation"})
    List<AuthEntityOperation> findAll();

    @Query("SELECT COUNT(eo) > 0 FROM AuthEntityOperation eo WHERE eo.entity.entityId = :entityId AND eo.operation.operationId = :operationId")
    boolean existsByEntityIdAndOperationId(@Param("entityId") Integer entityId, @Param("operationId") Integer operationId);

    @Query("SELECT COUNT(eo) > 0 FROM AuthEntityOperation eo WHERE eo.entity.entityId = :entityId AND eo.operation.operationId = :operationId AND eo.entityOperationId != :id")
    boolean existsByEntityIdAndOperationIdAndNotId(@Param("entityId") Integer entityId, @Param("operationId") Integer operationId, @Param("id") Integer id);
    
    @Query("SELECT eo FROM AuthEntityOperation eo LEFT JOIN FETCH eo.entity e LEFT JOIN FETCH eo.operation o WHERE " +
           "(:searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(e.entityName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(e.entityCode) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(o.operationName) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<AuthEntityOperation> searchEntityOperations(@Param("searchTerm") String searchTerm, Pageable pageable);
}

