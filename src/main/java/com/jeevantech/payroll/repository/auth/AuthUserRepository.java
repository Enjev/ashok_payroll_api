package com.jeevantech.payroll.repository.auth;

import com.jeevantech.payroll.entity.auth.AuthUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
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

    // =========================================================
    // Session Version — Single Active Session Support
    // =========================================================

    /**
     * Atomically increments the session_version for a user.
     * Called on every successful login. This single DB write
     * immediately invalidates all tokens issued before this moment.
     *
     * @param userId the user whose session is being rotated
     * @return number of rows updated (always 1)
     */
    @Modifying
    @Query("UPDATE AuthUser u SET u.sessionVersion = u.sessionVersion + 1 WHERE u.userId = :userId")
    int incrementSessionVersion(@Param("userId") Integer userId);

    /**
     * Returns only the session_version for a given user.
     * Lightweight projection — avoids full entity hydration.
     * Used by JwtAuthenticationFilter on every authenticated request.
     * Result is cached by SessionVersionCacheService (30s TTL).
     *
     * @param userId the user to look up
     * @return the current session version
     */
    @Query("SELECT u.sessionVersion FROM AuthUser u WHERE u.userId = :userId")
    Optional<Integer> findSessionVersionByUserId(@Param("userId") Integer userId);

    @Modifying
    @Query("UPDATE AuthUser u SET u.lastActiveAt = :lastActiveAt WHERE u.userId = :userId")
    int updateLastActiveAt(@Param("userId") Integer userId, @Param("lastActiveAt") java.time.LocalDateTime lastActiveAt);
}
