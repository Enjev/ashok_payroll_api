package com.jeevantech.payroll.service.auth;

import com.jeevantech.payroll.dto.request.auth.CreateSupportAccountRequest;
import com.jeevantech.payroll.dto.request.auth.UpdateSupportAccountRequest;
import com.jeevantech.payroll.dto.response.auth.SupportAccountResponse;
import com.jeevantech.payroll.entity.auth.AuthRole;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.auth.SupportLevel;
import com.jeevantech.payroll.entity.auth.UserType;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.auth.AuthRoleRepository;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.security.CachedUserPrincipalLoader;
import com.jeevantech.payroll.security.SessionVersionCacheService;
import com.jeevantech.payroll.util.PasswordValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;

/**
 * Creates and maintains the logins of our support team. Accounts are switched off, never deleted,
 * so that the change log keeps pointing at a real person.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupportAccountService {

    public static final String RESTRICTED_ROLE = com.jeevantech.payroll.security.SupportProtection.RESTRICTED_ROLE;

    private final AuthUserRepository userRepository;
    private final AuthRoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordValidator passwordValidator;
    private final CachedUserPrincipalLoader principalLoader;
    private final SessionVersionCacheService sessionVersionCache;

    @Transactional(readOnly = true)
    public List<SupportAccountResponse> list() {
        return userRepository.findByUserTypeOrderByUsername(UserType.SUPPORT).stream()
                .map(SupportAccountService::toResponse)
                .toList();
    }

    @Transactional
    public SupportAccountResponse create(CreateSupportAccountRequest request) {
        String username = request.getUsername().trim();
        String email = request.getEmail().trim();
        if (userRepository.existsByUsername(username)) {
            throw new DuplicateResourceException("User", "username", username);
        }
        requireFreeEmail(email, null);
        passwordValidator.validatePassword(request.getPassword());

        AuthUser user = AuthUser.builder()
                .userType(UserType.SUPPORT)
                .username(username)
                .fullName(request.getFullName().trim())
                .email(email)
                .passwordHash(passwordEncoder.encode(request.getPassword()))
                .isActive(true)
                .canLogin(true)
                .passwordLastChanged(LocalDateTime.now())
                .forcePwChange(true)
                .roles(new HashSet<>())
                .build();
        applyLevel(user, request.getSupportLevel());

        user = userRepository.save(user);
        log.info("Support account created: {} ({})", user.getUsername(), user.getSupportLevel());
        return toResponse(user);
    }

    @Transactional
    public SupportAccountResponse update(Integer userId, UpdateSupportAccountRequest request, Integer callerId) {
        AuthUser user = find(userId);
        boolean switchingOff = Boolean.FALSE.equals(request.getIsActive());
        boolean demoting = request.getSupportLevel() == SupportLevel.RESTRICTED
                && user.getSupportLevel() == SupportLevel.FULL;
        // Only a full account can reach this, so refusing to change your own keeps at least one.
        if (userId.equals(callerId) && (switchingOff || demoting)) {
            throw new ValidationException("You cannot switch off or restrict your own account. "
                    + "Ask another full support user to do it.");
        }

        if (request.getFullName() != null && !request.getFullName().isBlank()) {
            user.setFullName(request.getFullName().trim());
        }
        if (request.getEmail() != null && !request.getEmail().isBlank()) {
            String email = request.getEmail().trim();
            requireFreeEmail(email, userId);
            user.setEmail(email);
        }
        if (request.getSupportLevel() != null) {
            applyLevel(user, request.getSupportLevel());
        }
        if (request.getIsActive() != null) {
            user.setIsActive(request.getIsActive());
            user.setCanLogin(request.getIsActive());
        }

        userRepository.save(user);
        principalLoader.evict(user.getUsername());
        if (switchingOff) {
            endSessions(userId);
        }
        return toResponse(user);
    }

    @Transactional
    public void resetPassword(Integer userId, String newPassword) {
        AuthUser user = find(userId);
        passwordValidator.validatePassword(newPassword);

        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setPasswordLastChanged(LocalDateTime.now());
        user.setForcePwChange(true);
        user.setFailedOtpAttempts(0);
        user.setOtpLockoutUntil(null);

        userRepository.save(user);
        principalLoader.evict(user.getUsername());
        endSessions(userId);
    }

    private AuthUser find(Integer userId) {
        // Employee accounts are not reachable through the support screens.
        return userRepository.findById(userId)
                .filter(AuthUser::isSupport)
                .orElseThrow(() -> new ResourceNotFoundException("Support account", "id", userId));
    }

    private void requireFreeEmail(String email, Integer ownUserId) {
        userRepository.findByUserTypeAndEmailIgnoreCase(UserType.SUPPORT, email)
                .filter(other -> !other.getUserId().equals(ownUserId))
                .ifPresent(other -> {
                    throw new DuplicateResourceException("Support account", "email", email);
                });
    }

    private void applyLevel(AuthUser user, SupportLevel level) {
        user.setSupportLevel(level);
        user.getRoles().clear();
        if (level == SupportLevel.RESTRICTED) {
            AuthRole role = roleRepository.findByRoleCode(RESTRICTED_ROLE)
                    .orElseThrow(() -> new ResourceNotFoundException("Role", "code", RESTRICTED_ROLE));
            user.getRoles().add(role);
        }
    }

    private void endSessions(Integer userId) {
        userRepository.incrementSessionVersion(userId);
        sessionVersionCache.evictForUser(userId);
    }

    private static SupportAccountResponse toResponse(AuthUser user) {
        return SupportAccountResponse.builder()
                .userId(user.getUserId())
                .username(user.getUsername())
                .fullName(user.getFullName())
                .email(user.getEmail())
                .supportLevel(user.getSupportLevel())
                .isActive(user.getIsActive())
                .lastLoginAt(user.getLastLoginAt())
                .forcePwChange(user.getForcePwChange())
                .otpLockoutUntil(user.getOtpLockoutUntil())
                .build();
    }
}
