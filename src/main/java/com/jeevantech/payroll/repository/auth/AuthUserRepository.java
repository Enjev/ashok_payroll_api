package com.jeevantech.payroll.repository.auth;

import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.auth.SupportLevel;
import com.jeevantech.payroll.entity.auth.UserType;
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

    /** The user with their row locked until the transaction ends. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT u FROM AuthUser u WHERE u.userId = :userId")
    Optional<AuthUser> findByIdForUpdate(@Param("userId") Integer userId);

    Optional<AuthUser> findByEmployee_EmpNo(String empNo);

    boolean existsByUsername(String username);

    List<AuthUser> findByUserTypeOrderByUsername(UserType userType);

    Optional<AuthUser> findByUserTypeAndEmailIgnoreCase(UserType userType, String email);

    boolean existsByUserTypeAndSupportLevelAndIsActiveTrue(UserType userType, SupportLevel supportLevel);

    boolean existsByUserIdAndSupportLevel(Integer userId, SupportLevel supportLevel);

    boolean existsByUserIdAndUserType(Integer userId, UserType userType);

    /** Every authority that exists: what a full support account holds. */
    @Query(value =
            "SELECT e.entity_code || ':' || o.auth_operation_name FROM auth_entity_operation eo " +
            "  JOIN auth_entity e ON e.entity_id = eo.entity_id " +
            "  JOIN auth_operation o ON o.auth_operation_id = eo.auth_operation_id " +
            "UNION " +
            "SELECT p.perm_code FROM auth_permission p",
            nativeQuery = true)
    List<String> findAllAuthorityNames();

    /** The whole catalogue, in the shape of {@link #findCataloguePermissionRows}. */
    @Query(value =
            "SELECT eo.entity_operation_id, e.entity_code || ':' || o.auth_operation_name, e.entity_name, o.auth_operation_name " +
            "FROM auth_entity_operation eo " +
            "JOIN auth_entity e ON e.entity_id = eo.entity_id " +
            "JOIN auth_operation o ON o.auth_operation_id = eo.auth_operation_id", nativeQuery = true)
    List<Object[]> findAllCataloguePermissionRows();

    /** Every legacy permission, in the shape of {@link #findLegacyPermissionRows}. */
    @Query(value = "SELECT p.perm_id, p.perm_code, p.perm_group, p.description FROM auth_permission p",
            nativeQuery = true)
    List<Object[]> findAllLegacyPermissionRows();

    @Query("SELECT DISTINCT u FROM AuthUser u " +
            "LEFT JOIN FETCH u.roles r " +
            "LEFT JOIN FETCH r.permissions " +
            "LEFT JOIN FETCH r.roleEntityOperations reo " +
            "LEFT JOIN FETCH reo.entityOperation eo " +
            "LEFT JOIN FETCH eo.entity " +
            "LEFT JOIN FETCH eo.operation " +
            "WHERE u.username = :username")
    Optional<AuthUser> findByUsernameWithRolesAndPermissions(@Param("username") String username);

    /** The user and their employee, without the permission graph (see {@link #findAuthorityNames}). */
    @Query("SELECT u FROM AuthUser u LEFT JOIN FETCH u.employee WHERE u.username = :username")
    Optional<AuthUser> findByUsernameWithEmployee(@Param("username") String username);

    /**
     * Every authority the user holds, as the names Spring Security checks: ROLE_ + role code, the
     * ENTITY:OPERATION pairs from auth_role_entity_operation, and the legacy perm codes.
     *
     * <p>This is what {@link #findByUsernameWithRolesAndPermissions} was loaded for on every request,
     * and it fetched it by joining roles x legacy permissions x entity-operations in one statement:
     * a SUPER_ADMIN with 35 legacy and 416 catalogue permissions came back as 14,560 rows of seven
     * entities each, about three seconds per request against a remote database. As plain strings
     * it is one row per authority.
     */
    @Query(value =
            "SELECT 'ROLE_' || r.role_code FROM auth_user_role ur " +
            "  JOIN auth_role r ON r.role_id = ur.role_id WHERE ur.user_id = :userId " +
            "UNION " +
            "SELECT e.entity_code || ':' || o.auth_operation_name FROM auth_user_role ur " +
            "  JOIN auth_role_entity_operation reo ON reo.role_id = ur.role_id " +
            "  JOIN auth_entity_operation eo ON eo.entity_operation_id = reo.entity_operation_id " +
            "  JOIN auth_entity e ON e.entity_id = eo.entity_id " +
            "  JOIN auth_operation o ON o.auth_operation_id = eo.auth_operation_id " +
            "  WHERE ur.user_id = :userId " +
            "UNION " +
            "SELECT p.perm_code FROM auth_user_role ur " +
            "  JOIN auth_role_permission rp ON rp.role_id = ur.role_id " +
            "  JOIN auth_permission p ON p.perm_id = rp.perm_id WHERE ur.user_id = :userId",
            nativeQuery = true)
    java.util.List<String> findAuthorityNames(@Param("userId") Integer userId);

    /**
     * The user's catalogue permissions for the permissions screen: entity_operation_id, the
     * ENTITY:OPERATION code, the entity name and the operation name. One row per role grant, in
     * place of the roles x permissions x entity-operations graph (see {@link #findAuthorityNames}).
     */
    @Query(value =
            "SELECT eo.entity_operation_id, e.entity_code || ':' || o.auth_operation_name, e.entity_name, o.auth_operation_name " +
            "FROM auth_user_role ur " +
            "JOIN auth_role_entity_operation reo ON reo.role_id = ur.role_id " +
            "JOIN auth_entity_operation eo ON eo.entity_operation_id = reo.entity_operation_id " +
            "JOIN auth_entity e ON e.entity_id = eo.entity_id " +
            "JOIN auth_operation o ON o.auth_operation_id = eo.auth_operation_id " +
            "WHERE ur.user_id = :userId", nativeQuery = true)
    java.util.List<Object[]> findCataloguePermissionRows(@Param("userId") Integer userId);

    /** The user's legacy permissions: perm_id, perm_code, perm_group, description. */
    @Query(value =
            "SELECT p.perm_id, p.perm_code, p.perm_group, p.description " +
            "FROM auth_user_role ur " +
            "JOIN auth_role_permission rp ON rp.role_id = ur.role_id " +
            "JOIN auth_permission p ON p.perm_id = rp.perm_id " +
            "WHERE ur.user_id = :userId", nativeQuery = true)
    java.util.List<Object[]> findLegacyPermissionRows(@Param("userId") Integer userId);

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
     * Result is cached by SessionVersionCacheService (30 minute TTL, see CacheConfig).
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
