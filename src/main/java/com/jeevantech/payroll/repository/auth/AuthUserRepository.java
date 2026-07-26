package com.jeevantech.payroll.repository.auth;

import com.jeevantech.payroll.entity.auth.AuthUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface AuthUserRepository extends JpaRepository<AuthUser, Integer> {

    Optional<AuthUser> findByUsername(String username);

    Optional<AuthUser> findByEmployee_EmpNo(String empNo);

    boolean existsByUsername(String username);

    @Query("SELECT DISTINCT u FROM AuthUser u " +
            "LEFT JOIN FETCH u.roles r " +
            "LEFT JOIN FETCH r.permissions " +
            "LEFT JOIN FETCH r.roleEntityOperations reo " +
            "LEFT JOIN FETCH reo.entityOperation eo " +
            "LEFT JOIN FETCH eo.entity " +
            "LEFT JOIN FETCH eo.operation " +
            "WHERE u.username = :username")
    Optional<AuthUser> findByUsernameWithRolesAndPermissions(@Param("username") String username);

    @Query("SELECT u FROM AuthUser u WHERE u.username = :username AND u.isActive = true")
    Optional<AuthUser> findActiveUserByUsername(@Param("username") String username);

    @Query("SELECT DISTINCT u FROM AuthUser u " +
            "LEFT JOIN FETCH u.roles r " +
            "LEFT JOIN FETCH r.permissions " +
            "LEFT JOIN FETCH r.roleEntityOperations reo " +
            "LEFT JOIN FETCH reo.entityOperation eo " +
            "LEFT JOIN FETCH eo.entity " +
            "LEFT JOIN FETCH eo.operation " +
            "WHERE u.userId = :userId")
    Optional<AuthUser> findByIdWithRolesAndPermissions(@Param("userId") Integer userId);

    @Query("SELECT u FROM AuthUser u JOIN u.roles r WHERE r.roleCode = :roleCode AND u.isActive = true")
    List<AuthUser> findActiveUsersByRoleCode(@Param("roleCode") String roleCode);
}
