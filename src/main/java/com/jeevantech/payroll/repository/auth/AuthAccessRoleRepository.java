package com.jeevantech.payroll.repository.auth;

import com.jeevantech.payroll.entity.auth.AuthAccessRole;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AuthAccessRoleRepository extends JpaRepository<AuthAccessRole, Integer> {

    Optional<AuthAccessRole> findByAccessRoleName(String accessRoleName);

    List<AuthAccessRole> findByIsActive(Boolean isActive);

    @Query("SELECT ar FROM AuthAccessRole ar LEFT JOIN FETCH ar.role WHERE ar.accessId = :accessId")
    Optional<AuthAccessRole> findByIdWithRole(@Param("accessId") Integer accessId);

    @Query("SELECT ar FROM AuthAccessRole ar LEFT JOIN FETCH ar.role " +
           "WHERE (CAST(:searchTerm AS text) IS NULL OR LOWER(ar.accessRoleName) LIKE LOWER(CONCAT('%', CAST(:searchTerm AS text), '%')) " +
           "OR LOWER(ar.role.roleCode) LIKE LOWER(CONCAT('%', CAST(:searchTerm AS text), '%')))")
    Page<AuthAccessRole> findAllWithSearch(@Param("searchTerm") String searchTerm, Pageable pageable);

    @Query("SELECT ar FROM AuthAccessRole ar LEFT JOIN FETCH ar.role")
    List<AuthAccessRole> findAllWithRole();
}

