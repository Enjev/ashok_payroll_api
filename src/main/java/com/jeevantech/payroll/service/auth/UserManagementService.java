package com.jeevantech.payroll.service.auth;

import com.jeevantech.payroll.dto.request.auth.AssignRoleRequest;
import com.jeevantech.payroll.dto.request.auth.CreateUserRequest;
import com.jeevantech.payroll.dto.request.auth.UpdateUserRequest;
import com.jeevantech.payroll.dto.request.auth.AdminResetPasswordRequest;
import com.jeevantech.payroll.dto.response.auth.PermissionResponse;
import com.jeevantech.payroll.dto.response.auth.UserResponse;
import com.jeevantech.payroll.entity.auth.AuthRole;
import com.jeevantech.payroll.entity.auth.AuthUser;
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
                .map(this::mapToUserResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public UserResponse getUserById(Integer userId) {
        AuthUser user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));
        return mapToUserResponse(user);
    }

    @Transactional
    public UserResponse updateUser(Integer userId, UpdateUserRequest request) {
        log.info("Updating user: {}", userId);

        AuthUser user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));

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
        log.info("User updated successfully: {}", userId);

        return mapToUserResponse(user);
    }

    @Transactional
    public void resetUserPassword(Integer userId, AdminResetPasswordRequest request) {
        log.info("Admin resetting password for user: {}", userId);

        AuthUser user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));

        passwordValidator.validatePassword(request.getNewPassword());

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        user.setPasswordLastChanged(LocalDateTime.now());
        user.setForcePwChange(request.getForcePwChange() != null ? request.getForcePwChange() : true);

        userRepository.save(user);
        userRepository.incrementSessionVersion(userId);
        sessionVersionCacheService.evictForUser(userId);
        log.info("Password reset successfully by admin for user: {}", userId);
    }

    @Transactional
    public void assignRolesToUser(Integer userId, AssignRoleRequest request) {
        log.info("Assigning roles to user: {}", userId);

        AuthUser user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));

        Set<AuthRole> roles = new HashSet<>(roleRepository.findAllById(request.getRoleIds()));
        user.setRoles(roles);

        userRepository.save(user);
        log.info("Roles assigned successfully to user: {}", userId);
    }

    @Transactional(readOnly = true)
    public List<PermissionResponse> getUserPermissions(Integer userId) {
        AuthUser user = userRepository.findByIdWithRolesAndPermissions(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));

        List<PermissionResponse> permissionResponses = new ArrayList<>();
        Set<String> addedPermissions = new HashSet<>();

        for (AuthRole role : user.getRoles()) {
            log.debug("Processing role: {}", role.getRoleCode());
            if (role.getRoleEntityOperations() != null) {
                log.debug("REO count for role {}: {}", role.getRoleCode(), role.getRoleEntityOperations().size());
                for (var reo : role.getRoleEntityOperations()) {
                    var eo = reo.getEntityOperation();
                    if (eo != null && eo.getEntity() != null && eo.getOperation() != null) {
                        String entityCode = eo.getEntity().getEntityCode();
                        String opName = eo.getOperation().getOperationName();
                        String permissionString = entityCode + ":" + opName;
                        log.debug("Found Permission: {}", permissionString);

                        if (!addedPermissions.contains(permissionString)) {
                            permissionResponses.add(PermissionResponse.builder()
                                    .permId(eo.getEntityOperationId())
                                    .permCode(permissionString)
                                    .permGroup(eo.getEntity().getEntityName())
                                    .description(
                                            eo.getOperation().getOperationName() + " " + eo.getEntity().getEntityName())
                                    .build());
                            addedPermissions.add(permissionString);
                        }
                    }
                }
            }

            if (role.getPermissions() != null) {
                for (var perm : role.getPermissions()) {
                    if (perm.getPermCode() != null && !addedPermissions.contains(perm.getPermCode())) {
                        permissionResponses.add(PermissionResponse.builder()
                                .permId(perm.getPermId())
                                .permCode(perm.getPermCode())
                                .permGroup(perm.getPermGroup() != null ? perm.getPermGroup() : "Legacy")
                                .description(perm.getDescription() != null ? perm.getDescription() : perm.getPermCode())
                                .build());
                        addedPermissions.add(perm.getPermCode());
                    }
                }
            }
        }

        return permissionResponses;
    }

    @Transactional
    public void unlockOtp(Integer userId) {
        log.info("Admin unlocking OTP lockout for user ID: {}", userId);

        AuthUser user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));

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
                .empNo(user.getEmployee() != null ? user.getEmployee().getEmpNo() : null)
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
