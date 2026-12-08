package com.jeevantech.payroll.service.auth;

import com.jeevantech.payroll.security.CachedUserPrincipalLoader;
import com.jeevantech.payroll.security.SupportProtection;
import com.jeevantech.payroll.entity.auth.UserType;
import com.jeevantech.payroll.dto.request.auth.AssignRoleRequest;
import com.jeevantech.payroll.dto.request.auth.CreateUserRequest;
import com.jeevantech.payroll.dto.request.auth.UpdateUserRequest;
import com.jeevantech.payroll.dto.request.auth.AdminResetPasswordRequest;
import com.jeevantech.payroll.dto.response.auth.PermissionResponse;
import com.jeevantech.payroll.dto.response.auth.UserResponse;
import com.jeevantech.payroll.entity.auth.AuthRole;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.auth.SupportLevel;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.auth.AuthRoleRepository;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.util.PasswordValidator;
import com.jeevantech.payroll.security.SessionVersionCacheService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserManagementService {

    private final CachedUserPrincipalLoader principalLoader;
    private final AuthUserRepository userRepository;
    private final AuthRoleRepository roleRepository;
    private final EmpMasterRepository empMasterRepository;
    private final com.jeevantech.payroll.repository.auth.AuthOtpTokenRepository authOtpTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordValidator passwordValidator;
    private final SessionVersionCacheService sessionVersionCacheService;

    @Transactional(readOnly = true)
    public boolean isUsernameAvailable(String username) {
        return !userRepository.existsByUsername(username);
    }

    @Transactional
    public UserResponse createUser(CreateUserRequest request) {
        log.info("Creating user for employee: {}", request.getEmpNo());

        if (userRepository.existsByUsername(request.getUsername())) {
            throw new DuplicateResourceException("User", "username", request.getUsername());
        }

        EmpMaster employee = empMasterRepository.findById(request.getEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", request.getEmpNo()));

        if (userRepository.findByEmployee_EmpNo(request.getEmpNo()).isPresent()) {
            throw new DuplicateResourceException("User already exists for employee: " + request.getEmpNo());
        }

        passwordValidator.validatePassword(request.getPassword());

        AuthUser user = AuthUser.builder()
                .employee(employee)
                .username(request.getUsername())
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .isActive(true)
                .canLogin(true)
                .passwordLastChanged(LocalDateTime.now())
                .forcePwChange(true)
                .roles(new HashSet<>())
                .build();

        if (request.getRoleIds() != null && !request.getRoleIds().isEmpty()) {
            Set<AuthRole> roles = new HashSet<>(roleRepository.findAllById(request.getRoleIds()));
            SupportProtection.requireAssignable(roles);
            user.setRoles(roles);
        }

        user = userRepository.save(user);
        log.info("User created successfully: {}", user.getUsername());

        employee.setUserId(user.getUserId());
        empMasterRepository.save(employee);

        return mapToUserResponse(user);
    }

    @Transactional(readOnly = true)
    public List<UserResponse> getAllUsers() {
        return userRepository.findAll().stream()
                .filter(SupportProtection::canSee)
                .map(this::mapToUserResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public UserResponse getUserById(Integer userId) {
        AuthUser user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));
        SupportProtection.requireVisible(user);
        return mapToUserResponse(user);
    }

    @Transactional
    public UserResponse updateUser(Integer userId, UpdateUserRequest request) {
        log.info("Updating user: {}", userId);

        AuthUser user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));
        SupportProtection.requireEmployeeAccount(user);

        String previousUsername = user.getUsername();
        if (request.getUsername() != null) {
            if (!user.getUsername().equals(request.getUsername()) &&
                    userRepository.existsByUsername(request.getUsername())) {
                throw new DuplicateResourceException("User", "username", request.getUsername());
            }
            user.setUsername(request.getUsername());
        }

        if (request.getIsActive() != null) {
            user.setIsActive(request.getIsActive());
        }

        if (request.getCanLogin() != null) {
            user.setCanLogin(request.getCanLogin());
        }

        if (request.getForcePwChange() != null) {
            user.setForcePwChange(request.getForcePwChange());
        }

        user = userRepository.save(user);
        // Deactivate / lock-out / rename must bite on the next request, not after the principal cache TTL.
        principalLoader.evict(previousUsername);
        principalLoader.evict(user.getUsername());
        log.info("User updated successfully: {}", userId);

        return mapToUserResponse(user);
    }

    @Transactional
    public void resetUserPassword(Integer userId, AdminResetPasswordRequest request) {
        log.info("Admin resetting password for user: {}", userId);

        AuthUser user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));
        SupportProtection.requireEmployeeAccount(user);

        passwordValidator.validatePassword(request.getNewPassword());

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        user.setPasswordLastChanged(LocalDateTime.now());
        user.setForcePwChange(request.getForcePwChange() != null ? request.getForcePwChange() : true);

        userRepository.save(user);
        principalLoader.evict(user.getUsername());
        userRepository.incrementSessionVersion(userId);
        sessionVersionCacheService.evictForUser(userId);
        log.info("Password reset successfully by admin for user: {}", userId);
    }

    @Transactional
    public void assignRolesToUser(Integer userId, AssignRoleRequest request) {
        log.info("Assigning roles to user: {}", userId);

        AuthUser user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));
        SupportProtection.requireEmployeeAccount(user);

        Set<AuthRole> roles = new HashSet<>(roleRepository.findAllById(request.getRoleIds()));
        SupportProtection.requireAssignable(roles);
        user.setRoles(roles);

        userRepository.save(user);
        principalLoader.evict(user.getUsername());
        log.info("Roles assigned successfully to user: {}", userId);
    }

    @Transactional(readOnly = true)
    public List<PermissionResponse> getUserPermissions(Integer userId) {
        // Reading your own permissions happens on every page, so that path adds no query.
        boolean hidden = !SupportProtection.callerIs(userId) && !SupportProtection.callerIsFullSupport()
                && userRepository.existsByUserIdAndUserType(userId, UserType.SUPPORT);
        if (hidden || !userRepository.existsById(userId)) {
            throw new ResourceNotFoundException("User", "id", userId);
        }

        // Two flat queries. The screen loads this on every page, and the old fetch of the whole
        // roles x permissions x entity-operations graph returned 14,560 rows for a SUPER_ADMIN.
        // Same fields and the same de-duplication as before: catalogue permissions, then legacy ones
        // whose code is not already listed.
        List<PermissionResponse> permissionResponses = new ArrayList<>();
        Set<String> addedPermissions = new HashSet<>();

        // A full support account holds everything without being granted any of it.
        boolean everything = userRepository.existsByUserIdAndSupportLevel(userId, SupportLevel.FULL);

        for (Object[] r : everything ? userRepository.findAllCataloguePermissionRows()
                : userRepository.findCataloguePermissionRows(userId)) {
            String permissionString = (String) r[1];
            if (permissionString == null || !addedPermissions.add(permissionString)) continue;
            String entityName = (String) r[2];
            String opName = (String) r[3];
            permissionResponses.add(PermissionResponse.builder()
                    .permId(r[0] != null ? ((Number) r[0]).intValue() : null)
                    .permCode(permissionString)
                    .permGroup(entityName)
                    .description(opName + " " + entityName)
                    .build());
        }

        for (Object[] r : everything ? userRepository.findAllLegacyPermissionRows()
                : userRepository.findLegacyPermissionRows(userId)) {
            String permCode = (String) r[1];
            if (permCode == null || !addedPermissions.add(permCode)) continue;
            permissionResponses.add(PermissionResponse.builder()
                    .permId(r[0] != null ? ((Number) r[0]).intValue() : null)
                    .permCode(permCode)
                    .permGroup(r[2] != null ? (String) r[2] : "Legacy")
                    .description(r[3] != null ? (String) r[3] : permCode)
                    .build());
        }

        return permissionResponses;
    }

    @Transactional
    public void unlockOtp(Integer userId) {
        log.info("Admin unlocking OTP lockout for user ID: {}", userId);

        AuthUser user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));
        SupportProtection.requireVisible(user);

        user.setFailedOtpAttempts(0);
        user.setOtpLockoutUntil(null);
        userRepository.save(user);

        if (authOtpTokenRepository != null) {
            authOtpTokenRepository.invalidateAllUserTokens(userId, LocalDateTime.now());
        }

        log.info("OTP lockout successfully cleared for user: {} (userId: {})", user.getUsername(), userId);
    }

    private UserResponse mapToUserResponse(AuthUser user) {
        List<String> roles = user.getRoles().stream()
                .map(AuthRole::getRoleCode)
                .collect(Collectors.toList());

        return UserResponse.builder()
                .userId(user.getUserId())
                .empNo(user.getEmpNo())
                .userType(user.getUserType())
                .supportLevel(user.getSupportLevel())
                .fullName(user.getFullName())
                .username(user.getUsername())
                .isActive(user.getIsActive())
                .canLogin(user.getCanLogin())
                .lastLoginAt(user.getLastLoginAt())
                .forcePwChange(user.getForcePwChange())
                .is2faEnabled(user.getIs2faEnabled())
                .otpLockoutUntil(user.getOtpLockoutUntil())
                .failedOtpAttempts(user.getFailedOtpAttempts())
                .roles(roles)
                .build();
    }
}
