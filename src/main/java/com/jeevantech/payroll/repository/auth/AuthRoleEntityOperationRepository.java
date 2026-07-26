package com.jeevantech.payroll.repository.auth;

import com.jeevantech.payroll.entity.auth.AuthRoleEntityOperation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AuthRoleEntityOperationRepository extends JpaRepository<AuthRoleEntityOperation, Integer> {

    /**
     * Find all role-entity-operation mappings for a specific role
     */
    @Query("SELECT reo FROM AuthRoleEntityOperation reo " +
            "LEFT JOIN FETCH reo.entityOperation eo " +
            "LEFT JOIN FETCH eo.entity " +
            "LEFT JOIN FETCH eo.operation " +
            "WHERE reo.role.roleId = :roleId")
    List<AuthRoleEntityOperation> findByRole_RoleId(@Param("roleId") Integer roleId);

    /**
     * Find all role-entity-operation mappings for a specific entity-operation
     */
    @Query("SELECT reo FROM AuthRoleEntityOperation reo " +
            "WHERE reo.entityOperation.entityOperationId = :entityOperationId")
    List<AuthRoleEntityOperation> findByEntityOperation_EntityOperationId(
            @Param("entityOperationId") Integer entityOperationId);

    /**
     * Find a specific role-entity-operation mapping
     */
    @Query("SELECT reo FROM AuthRoleEntityOperation reo " +
            "WHERE reo.role.roleId = :roleId " +
            "AND reo.entityOperation.entityOperationId = :entityOperationId")
    Optional<AuthRoleEntityOperation> findByRole_RoleIdAndEntityOperation_EntityOperationId(
            @Param("roleId") Integer roleId,
            @Param("entityOperationId") Integer entityOperationId);

    /**
     * Check if a role has access to a specific entity-operation
     */
    @Query("SELECT CASE WHEN COUNT(reo) > 0 THEN true ELSE false END " +
            "FROM AuthRoleEntityOperation reo " +
            "WHERE reo.role.roleId = :roleId " +
            "AND reo.entityOperation.entityOperationId = :entityOperationId")
    boolean existsByRole_RoleIdAndEntityOperation_EntityOperationId(
            @Param("roleId") Integer roleId,
            @Param("entityOperationId") Integer entityOperationId);

    /**
     * Delete a specific role-entity-operation mapping
     */
    @Modifying
    @Query("DELETE FROM AuthRoleEntityOperation reo " +
            "WHERE reo.role.roleId = :roleId " +
            "AND reo.entityOperation.entityOperationId = :entityOperationId")
    void deleteByRole_RoleIdAndEntityOperation_EntityOperationId(
            @Param("roleId") Integer roleId,
            @Param("entityOperationId") Integer entityOperationId);
}
