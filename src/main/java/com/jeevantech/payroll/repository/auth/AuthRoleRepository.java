package com.jeevantech.payroll.repository.auth;

import com.jeevantech.payroll.entity.auth.AuthRole;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AuthRoleRepository extends JpaRepository<AuthRole, Integer> {

    Optional<AuthRole> findByRoleCode(String roleCode);

    Optional<AuthRole> findByRoleCodeIgnoreCase(String roleCode);

    List<AuthRole> findByIsActive(Boolean isActive);

    @Query("SELECT r FROM AuthRole r LEFT JOIN FETCH r.permissions WHERE r.roleId = :roleId")
    Optional<AuthRole> findByIdWithPermissions(@Param("roleId") Integer roleId);

    @Query("SELECT r FROM AuthRole r LEFT JOIN FETCH r.permissions WHERE r.roleCode = :roleCode")
    Optional<AuthRole> findByRoleCodeWithPermissions(@Param("roleCode") String roleCode);

    @Query("SELECT DISTINCT r FROM AuthRole r LEFT JOIN FETCH r.permissions")
    List<AuthRole> findAllWithPermissions();
    
    @Query("SELECT r FROM AuthRole r WHERE " +
           "(:searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(r.roleCode) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(r.roleDescription) LIKE LOWER(CONCAT('%', :searchTerm, '%'))) AND " +
           "(:showSupportRole = TRUE OR r.roleCode <> 'SUPPORT_RESTRICTED')")
    Page<AuthRole> searchRoles(@Param("searchTerm") String searchTerm,
            @Param("showSupportRole") boolean showSupportRole, Pageable pageable);
}

