package com.jeevantech.payroll.service.auth;
import com.jeevantech.payroll.service.system.EmailService;
import com.jeevantech.payroll.audit.LoginEventLog;

import com.jeevantech.payroll.dto.request.auth.ChangePasswordRequest;
import com.jeevantech.payroll.dto.request.auth.LoginRequest;
import com.jeevantech.payroll.dto.request.auth.SignupRequest;
import com.jeevantech.payroll.dto.response.auth.LoginResponse;
import com.jeevantech.payroll.entity.auth.AuthPasswordHistory;
import com.jeevantech.payroll.entity.auth.AuthRole;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.auth.UserType;
import com.jeevantech.payroll.entity.employee.EmpContactDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.exception.*;
import com.jeevantech.payroll.repository.auth.AuthPasswordHistoryRepository;
import com.jeevantech.payroll.repository.auth.AuthRoleRepository;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.employee.EmpContactDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.security.JwtTokenProvider;
import com.jeevantech.payroll.security.UserPrincipal;
import com.jeevantech.payroll.service.storage.FileStorageService;
import com.jeevantech.payroll.util.PasswordValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.jeevantech.payroll.dto.request.auth.ResendOtpRequest;
import com.jeevantech.payroll.dto.request.auth.VerifyOtpRequest;
import com.jeevantech.payroll.entity.auth.AuthOtpToken;
import com.jeevantech.payroll.repository.auth.AuthOtpTokenRepository;
import com.jeevantech.payroll.repository.auth.PasswordResetTokenRepository;
import com.jeevantech.payroll.security.CustomUserDetailsService;
import com.jeevantech.payroll.security.SessionVersionCacheService;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

        private final AuthUserRepository userRepository;
        private final AuthRoleRepository roleRepository;
        private final AuthPasswordHistoryRepository passwordHistoryRepository;
        private final EmpMasterRepository empMasterRepository;
        private final EmpContactDetailRepository contactDetailRepository;
        private final PasswordResetTokenRepository passwordResetTokenRepository;
        private final AuthOtpTokenRepository authOtpTokenRepository;
        private final AuthenticationManager authenticationManager;
        private final PasswordEncoder passwordEncoder;
        private final JwtTokenProvider tokenProvider;
        private final PasswordValidator passwordValidator;
        private final CustomUserDetailsService userDetailsService;
        private final EmailService emailService;
        private final SessionVersionCacheService sessionVersionCache;
        private final FileStorageService fileStorageService;
        private final LoginEventLog loginEventLog;

        @Value("${app.jwt.expiration-ms}")
        private long jwtExpirationMs;

        @Value("${app.security.password.history-count:3}")
        private int passwordHistoryCount;

        @Value("${app.security.password-reset.expiry-minutes:15}")
        private int passwordResetExpiryMinutes;

        @Value("${app.security.session.idle-timeout-minutes:30}")
        private int sessionIdleTimeoutMinutes;

        /**
         * Environment-level kill switch for the login OTP step, on top of the per-user
         * {@code is_2fa_enabled} flag. Defaults to enabled so an unset value can never
         * silently weaken authentication — it has to be turned off deliberately, per
         * environment, which is what staging does while OTP email delivery is unresolved.
         */
        @Value("${app.security.two-factor.enabled:true}")
        private boolean twoFactorEnabled;

        /**
         * The same switch for support accounts, which have their own: turning OTP off for the
         * company's users must not also weaken the accounts that can see everything.
         */
        @Value("${app.security.two-factor.support-enabled:true}")
        private boolean supportTwoFactorEnabled;

        private boolean otpRequired(AuthUser user) {
                boolean enabled = user.isSupport() ? supportTwoFactorEnabled : twoFactorEnabled;
                return enabled && Boolean.TRUE.equals(user.getIs2faEnabled());
        }

        /** Where this account's one-time code goes, or null when there is no address for it. */
        private String otpEmailFor(AuthUser user) {
                if (user.isSupport()) {
                        return user.getEmail();
                }
                String email = contactDetailRepository
                                .findFirstByEmployee_EmpNoOrderByIsPrimaryDesc(user.getEmpNo())
                                .map(EmpContactDetail::getEmailId)
                                .filter(value -> value != null && !value.isBlank())
                                .orElse(null);
                // Fall back to the login name when it is itself an email address. Every staff
                // account here signs in with one, so insisting on a separate contact row meant
                // accounts with a perfectly good address on file could not receive a code at all,
                // which is what locked ADMIN001 out.
                if (email == null && looksLikeEmailAddress(user.getUsername())) {
                        email = user.getUsername().trim();
                        log.info("No contact email on record for {}; sending the code to the account's "
                                        + "own username instead.", user.getEmpNo());
                }
                return email;
        }

        /**
         * States the effective two-factor setting at startup. A security control that can be
         * switched off by an environment variable should never be something you have to read
         * the deployment config to discover — if it is off, the log says so on every boot.
         */
        @jakarta.annotation.PostConstruct
        void logTwoFactorSetting() {
                if (twoFactorEnabled) {
                        log.info("Login OTP step is ENABLED (accounts with is_2fa_enabled will be challenged)");
                } else {
                        log.warn("Login OTP step is DISABLED for this environment "
                                        + "(app.security.two-factor.enabled=false) — passwords alone grant access, "
                                        + "even for accounts whose is_2fa_enabled flag is set");
                }
                if (!supportTwoFactorEnabled) {
                        log.warn("Login OTP step is DISABLED for support accounts "
                                        + "(app.security.two-factor.support-enabled=false)");
                }
        }

        /**
         * Whether a login name can be used as a delivery address for the OTP. Deliberately a
         * shape check and nothing more — this only decides where to send a code the account
         * holder already proved they own by supplying the correct password, so the cost of
         * being slightly permissive is a bounced email, not a disclosure.
         */
        private boolean looksLikeEmailAddress(String username) {
                if (username == null) {
                        return false;
                }
                String trimmed = username.trim();
                int at = trimmed.indexOf('@');
                return at > 0
                                && at == trimmed.lastIndexOf('@')
                                && trimmed.indexOf('.', at) > at + 1
                                && !trimmed.endsWith(".")
                                && !trimmed.contains(" ");
        }

        @Transactional
        public LoginResponse login(LoginRequest request) {
                log.info("Login attempt for username: {}", request.getUsername());

                Authentication authentication = authenticationManager.authenticate(
                                new UsernamePasswordAuthenticationToken(loginName(request.getUsername()),
                                                request.getPassword()));

                SecurityContextHolder.getContext().setAuthentication(authentication);
                UserPrincipal userPrincipal = (UserPrincipal) authentication.getPrincipal();

                AuthUser user = userRepository.findById(userPrincipal.getUserId())
                                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userPrincipal.getUserId()));

                // Check OTP Lockout
                if (user.getOtpLockoutUntil() != null) {
                        if (LocalDateTime.now().isBefore(user.getOtpLockoutUntil())) {
                                throw new InvalidCredentialsException("Account is temporarily locked due to too many failed OTP attempts. Please try again later.");
                        } else {
                                // Lockout has expired. Reset the fail counter so they get 5 fresh attempts.
                                user.setFailedOtpAttempts(0);
                                user.setOtpLockoutUntil(null);
                        }
                }

                if (!otpRequired(user) && Boolean.TRUE.equals(user.getIs2faEnabled())) {
                        log.warn("Skipping the login OTP step for {}: it is disabled for this environment",
                                        user.getUsername());
                }

                if (otpRequired(user)) {
                        // Resolved before the OTP is generated so a missing address fails cleanly
                        // instead of leaving a live OTP behind. Not a ResourceNotFoundException:
                        // that is a bare 404 from /auth/login after the password was accepted.
                        String otpEmail = otpEmailFor(user);
                        if (otpEmail == null) {
                                throw new InvalidCredentialsException(
                                                "Two-factor authentication is enabled for this account, but there is no "
                                                + "email address on the employee record to send the code to. Add a "
                                                + "contact email for " + user.getEmpNo()
                                                + ", or ask an administrator to disable two-factor for this account.");
                        }

                        // Generate 6-digit OTP
                        String otp = String.format("%06d", new SecureRandom().nextInt(1_000_000));
                        
                        // Invalidate previous unused OTPs
                        authOtpTokenRepository.invalidateAllUserTokens(user.getUserId(), LocalDateTime.now());

                        AuthOtpToken otpToken = AuthOtpToken.builder()
                                .user(user)
                                .otpCode(otp)
                                .expiresAt(LocalDateTime.now().plusMinutes(5)) // 5 minutes expiry
                                .used(false)
                                .build();
                        authOtpTokenRepository.save(otpToken);

                        emailService.sendLoginOtpEmail(otpEmail, user.getUsername(), otp, 5);

                        String tempAuthToken = tokenProvider.generatePreAuthToken(user.getUsername(), user.getUserId().longValue());

                        return LoginResponse.builder()
                                .requires2Fa(true)
                                .tempAuthToken(tempAuthToken)
                                .build();
                }

                return finalizeLogin(userPrincipal, user, authentication);
        }

        /**
         * Support accounts may sign in with their email as well as their username, as Forgot
         * Password already allows. A username match wins; anything else is passed on unchanged so
         * an unknown name fails the same way a wrong password does.
         */
        private String loginName(String identifier) {
                if (userRepository.existsByUsername(identifier)) {
                        return identifier;
                }
                return userRepository.findByUserTypeAndEmailIgnoreCase(UserType.SUPPORT, identifier)
                                .map(AuthUser::getUsername)
                                .orElse(identifier);
        }

        // noRollbackFor: a wrong code is answered with this exception, and the attempt count and
        // lockout written just before it must still be committed.
        @Transactional(noRollbackFor = InvalidCredentialsException.class)
        public LoginResponse verifyOtp(VerifyOtpRequest request) {
                if (!tokenProvider.validateToken(request.getTempAuthToken()) || !tokenProvider.isPreAuthToken(request.getTempAuthToken())) {
                        throw new InvalidCredentialsException("Invalid or expired temporary authentication token");
                }

                Long userId = tokenProvider.getUserIdFromToken(request.getTempAuthToken());
                // Row lock: guesses sent in parallel are counted one after another.
                AuthUser user = userRepository.findByIdForUpdate(Math.toIntExact(userId))
                                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));

                if (user.getOtpLockoutUntil() != null) {
                        if (LocalDateTime.now().isBefore(user.getOtpLockoutUntil())) {
                                throw new InvalidCredentialsException("Account is temporarily locked due to too many failed OTP attempts. Please try again later.");
                        } else {
                                // Lockout has expired. Reset the fail counter.
                                user.setFailedOtpAttempts(0);
                                user.setOtpLockoutUntil(null);
                        }
                }

                com.jeevantech.payroll.entity.auth.AuthOtpToken otpToken = authOtpTokenRepository
                                .findTopByUserUserIdAndUsedFalseOrderByCreatedAtDesc(user.getUserId())
                                .orElseThrow(() -> new InvalidCredentialsException("No active OTP found. Please login again."));

                if (otpToken.isExpired() || !otpToken.getOtpCode().equals(request.getOtpCode())) {
                        user.setFailedOtpAttempts(user.getFailedOtpAttempts() + 1);
                        if (user.getFailedOtpAttempts() >= 5) {
                                user.setOtpLockoutUntil(LocalDateTime.now().plusHours(12));
                                userRepository.save(user);
                                throw new InvalidCredentialsException("Account locked for 12 hours due to 5 consecutive failed OTP attempts.");
                        }
                        userRepository.save(user);
                        throw new InvalidCredentialsException("Invalid or expired OTP");
                }

                // OTP is valid
                otpToken.setUsed(true);
                otpToken.setUsedAt(LocalDateTime.now());
                authOtpTokenRepository.save(otpToken);

                user.setFailedOtpAttempts(0);
                user.setOtpLockoutUntil(null);
                // We don't save 'user' here to avoid a double-save, because finalizeLogin will save it.

                UserPrincipal userPrincipal = (UserPrincipal) userDetailsService.loadUserByUsername(user.getUsername());
                Authentication authentication = new UsernamePasswordAuthenticationToken(userPrincipal, null, userPrincipal.getAuthorities());
                SecurityContextHolder.getContext().setAuthentication(authentication);

                return finalizeLogin(userPrincipal, user, authentication);
        }

        @Transactional
        public LoginResponse resendOtp(ResendOtpRequest request) {
                if (!tokenProvider.validateToken(request.getTempAuthToken()) || !tokenProvider.isPreAuthToken(request.getTempAuthToken())) {
                        throw new InvalidCredentialsException("Invalid or expired temporary authentication token");
                }

                Long userId = tokenProvider.getUserIdFromToken(request.getTempAuthToken());
                AuthUser user = userRepository.findById(Math.toIntExact(userId))
                                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));

                if (user.getOtpLockoutUntil() != null) {
                        if (LocalDateTime.now().isBefore(user.getOtpLockoutUntil())) {
                                throw new InvalidCredentialsException("Account is temporarily locked due to too many failed OTP attempts. Please try again later.");
                        } else {
                                user.setFailedOtpAttempts(0);
                                user.setOtpLockoutUntil(null);
                        }
                }

                String otpEmail = otpEmailFor(user);

                if (otpEmail == null) {
                        throw new InvalidCredentialsException(
                                        "Two-factor authentication is enabled for this account, but there is no "
                                        + "email address on the employee record to send the code to.");
                }

                // Invalidate previous unused OTPs
                authOtpTokenRepository.invalidateAllUserTokens(user.getUserId(), LocalDateTime.now());

                // Generate new 6-digit OTP
                String otp = String.format("%06d", new SecureRandom().nextInt(1_000_000));

                AuthOtpToken otpToken = AuthOtpToken.builder()
                        .user(user)
                        .otpCode(otp)
                        .expiresAt(LocalDateTime.now().plusMinutes(5)) // 5 minutes validity
                        .used(false)
                        .build();
                authOtpTokenRepository.save(otpToken);

                emailService.sendLoginOtpEmail(otpEmail, user.getUsername(), otp, 5);

                String tempAuthToken = tokenProvider.generatePreAuthToken(user.getUsername(), user.getUserId().longValue());

                return LoginResponse.builder()
                        .requires2Fa(true)
                        .tempAuthToken(tempAuthToken)
                        .build();
        }

        private LoginResponse finalizeLogin(UserPrincipal userPrincipal, AuthUser user, Authentication authentication) {
                // ── Strict Single Active Session Check ────────────────────────
                if (Boolean.TRUE.equals(user.getIsLoggedIn()) && user.getLastActiveAt() != null) {
                        long minutesIdle = Duration.between(user.getLastActiveAt(), LocalDateTime.now()).toMinutes();
                        if (minutesIdle < sessionIdleTimeoutMinutes) {
                                log.info("Active session overwritten for {}: previous session was idle for {} mins. Incrementing session version to invalidate old token.", user.getUsername(), minutesIdle);
                        }
                }
                
                int newSessionVersion = (user.getSessionVersion() != null ? user.getSessionVersion() : 0) + 1;
                user.setSessionVersion(newSessionVersion);
                user.setLastLoginAt(LocalDateTime.now());
                user.setLastActiveAt(LocalDateTime.now());
                user.setIsLoggedIn(true);
                userRepository.save(user);
                loginEventLog.loggedIn(user.getUsername());

                // Evict the stale cache entry so the next filter validation
                // immediately reads the new version from DB.
                sessionVersionCache.evictForUser(userPrincipal.getUserId());
                // ──────────────────────────────────────────────────────────────

                // Generate access and refresh tokens — both carry the new version
                String accessToken = tokenProvider.generateAccessToken(
                                userPrincipal.getUsername(),
                                userPrincipal.getUserId().longValue(),
                                userPrincipal.getEmpNo(),
                                authentication,
                                newSessionVersion);
                String refreshToken = tokenProvider.generateRefreshToken(
                                userPrincipal.getUsername(),
                                userPrincipal.getUserId().longValue(),
                                newSessionVersion);

                // Get roles
                List<String> roles = authentication.getAuthorities().stream()
                                .map(item -> item.getAuthority())
                                .filter(auth -> auth.startsWith("ROLE_"))
                                .map(role -> role.substring(5)) // Remove "ROLE_" prefix
                                .toList();

                LoginResponse.UserInfo userInfo = LoginResponse.UserInfo.builder()
                                .userId(userPrincipal.getUserId())
                                .username(userPrincipal.getUsername())
                                .empNo(userPrincipal.getEmpNo())
                                .userType(user.getUserType())
                                .supportLevel(user.getSupportLevel())
                                .fullName(user.getFullName())
                                .forcePwChange(user.getForcePwChange())
                                .employeePhotoId(user.getEmployee() != null
                                                ? fileStorageService.toPresignedUrl(user.getEmployee().getPhoto())
                                                : null)
                                .roles(roles)
                                .build();

                return LoginResponse.builder()
                                .accessToken(accessToken)
                                .refreshToken(refreshToken)
                                .tokenType("Bearer")
                                .requires2Fa(false)
                                .expiresIn(tokenProvider.getAccessTokenExpirationMs() / 1000) // Convert to seconds
                                .refreshExpiresIn(tokenProvider.getRefreshTokenExpirationMs() / 1000)
                                .user(userInfo)
                                .build();
        }

        @Transactional
        public void logout(Integer userId) {
                AuthUser user = userRepository.findById(userId)
                                .orElseThrow(() -> new ResourceNotFoundException("User", "id", userId));

                user.setIsLoggedIn(false);

                // Bump the session version so any outstanding access tokens
                // (valid up to 24h) are immediately rejected by JwtAuthenticationFilter.
                userRepository.incrementSessionVersion(userId);
                sessionVersionCache.evictForUser(userId);

                userRepository.save(user);

                loginEventLog.loggedOut(user.getUsername());

                log.info("User {} explicitly logged out. Session freed and tokens invalidated.", user.getUsername());
        }

        @Transactional
        public void signup(SignupRequest request) {
                log.info("Creating new user account for employee: {}", request.getEmpNo());

                // Validate employee exists
                EmpMaster employee = empMasterRepository.findById(request.getEmpNo())
                                .orElseThrow(() -> new EmployeeNotFoundException(request.getEmpNo(), "emp_no"));

                // Check if user already exists
                if (userRepository.existsByUsername(request.getUsername())) {
                        throw new DuplicateResourceException("User", "username", request.getUsername());
                }

                // Validate email matches employee
                EmpContactDetail contact = contactDetailRepository.findFirstByEmployee_EmpNoOrderByIsPrimaryDesc(request.getEmpNo())
                                .orElseThrow(() -> new ResourceNotFoundException(
                                                "Contact details not found for employee: " + request.getEmpNo()));

                if (!contact.getEmailId().equalsIgnoreCase(request.getEmail())) {
                        throw new com.jeevantech.payroll.exception.ValidationException("Email does not match employee records");
                }

                // Validate password
                passwordValidator.validatePassword(request.getPassword());

                // Create user
                AuthUser user = AuthUser.builder()
                                .employee(employee)
                                .username(request.getUsername())
                                .passwordHash(passwordEncoder.encode(request.getPassword()))
                                .isActive(true)
                                .passwordLastChanged(LocalDateTime.now())
                                .forcePwChange(true)
                                .roles(new HashSet<>())
                                .build();

                // Assign default EMPLOYEE role
                AuthRole employeeRole = roleRepository.findByRoleCode("EMPLOYEE")
                                .orElseThrow(() -> new ResourceNotFoundException("Role", "code", "EMPLOYEE"));
                user.getRoles().add(employeeRole);

                userRepository.save(user);

                // Save password history
                savePasswordHistory(user, user.getPasswordHash());

                log.info("User account created successfully for: {}", request.getUsername());
        }

        @Transactional
        public void changePassword(ChangePasswordRequest request) {
                Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
                String username = authentication.getName();

                AuthUser user = userRepository.findByUsername(username)
                                .orElseThrow(() -> new ResourceNotFoundException("User", "username", username));

                // Verify current password
                if (!passwordEncoder.matches(request.getCurrentPassword(), user.getPasswordHash())) {
                        throw new InvalidPasswordException("Current password is incorrect");
                }

                // Validate new password
                passwordValidator.validatePassword(request.getNewPassword());

                // Check if new password matches current
                if (passwordEncoder.matches(request.getNewPassword(), user.getPasswordHash())) {
                        throw new InvalidPasswordException("New password must be different from current password");
                }

                // Check password history
                checkPasswordHistory(user, request.getNewPassword());

                // Update password
                user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
                user.setPasswordLastChanged(LocalDateTime.now());
                user.setForcePwChange(false);
                userRepository.save(user);

                // Save to history
                savePasswordHistory(user, user.getPasswordHash());

                // Invalidate all outstanding tokens so the old password cannot be used
                userRepository.incrementSessionVersion(user.getUserId());
                sessionVersionCache.evictForUser(user.getUserId());

                log.info("Password changed successfully for user: {}", username);
        }

        @Transactional
        public void forgotPassword(String identifier) {
                log.info("Password reset requested for identifier: {}", identifier);

                AuthUser user = userRepository.findByUsername(identifier)
                                .or(() -> userRepository.findByUserTypeAndEmailIgnoreCase(UserType.SUPPORT, identifier))
                                .orElse(null);
                if (user != null && user.isSupport()) {
                        sendResetLink(user, user.getEmail());
                        return;
                }
                EmpContactDetail contact = null;

                if (user != null && user.getEmployee() != null) {
                        contact = contactDetailRepository.findFirstByEmployee_EmpNoOrderByIsPrimaryDesc(user.getEmployee().getEmpNo()).orElse(null);
                }

                if (user == null || contact == null) {
                        contact = contactDetailRepository.findFirstByEmailIdAndIsPrimaryTrue(identifier)
                                        .or(() -> contactDetailRepository.findFirstByEmailId(identifier))
                                        .orElseThrow(() -> new ResourceNotFoundException(
                                                        "No account found with identifier: " + identifier));

                        user = userRepository.findByEmployee_EmpNo(contact.getEmployee().getEmpNo())
                                        .orElseThrow(() -> new ResourceNotFoundException(
                                                        "User account not found for this email"));
                }

                String targetEmail = (contact != null && contact.getEmailId() != null) ? contact.getEmailId() : identifier;
                sendResetLink(user, targetEmail);
        }

        private void sendResetLink(AuthUser user, String targetEmail) {

                // Invalidate all previous reset tokens for this user
                passwordResetTokenRepository.invalidateAllUserTokens(user.getUserId());

                // Generate secure reset token
                String token = java.util.UUID.randomUUID().toString();

                // Create token entity with 15 minutes expiration
                com.jeevantech.payroll.entity.auth.PasswordResetToken resetToken = 
                        com.jeevantech.payroll.entity.auth.PasswordResetToken.builder()
                                .token(token)
                                .user(user)
                                .email(targetEmail)
                                .expiresAt(LocalDateTime.now().plusMinutes(passwordResetExpiryMinutes))
                                .used(false)
                                .build();

                passwordResetTokenRepository.save(resetToken);

                // Send email with reset link
                emailService.sendPasswordResetEmail(targetEmail, user.getUsername(), token);

                log.info("Password reset token created and email sent for user: {}", user.getUsername());
        }

        @Transactional
        public void resetPassword(String resetToken, String newPassword) {
                log.info("Processing password reset with token");

                // Find token
                com.jeevantech.payroll.entity.auth.PasswordResetToken token = 
                        passwordResetTokenRepository.findByToken(resetToken)
                                .orElseThrow(() -> new InvalidCredentialsException("Invalid or expired reset token"));

                // Validate token
                if (!token.isValid()) {
                        if (token.getUsed()) {
                                throw new InvalidCredentialsException("This reset token has already been used");
                        }
                        if (token.isExpired()) {
                                throw new InvalidCredentialsException("This reset token has expired. Please request a new one.");
                        }
                        throw new InvalidCredentialsException("Invalid reset token");
                }

                AuthUser user = token.getUser();

                // Validate new password
                passwordValidator.validatePassword(newPassword);

                // Check password history
                checkPasswordHistory(user, newPassword);

                // Update password
                String encodedPassword = passwordEncoder.encode(newPassword);
                user.setPasswordHash(encodedPassword);
                user.setPasswordLastChanged(LocalDateTime.now());
                user.setForcePwChange(false);
                userRepository.save(user);

                // Save to password history
                savePasswordHistory(user, encodedPassword);

                // Mark token as used
                token.setUsed(true);
                token.setUsedAt(LocalDateTime.now());
                passwordResetTokenRepository.save(token);

                // Invalidate all outstanding tokens so the old (compromised) password cannot be used
                userRepository.incrementSessionVersion(user.getUserId());
                sessionVersionCache.evictForUser(user.getUserId());

                log.info("Password reset successfully for user: {}", user.getUsername());
        }

        @Transactional(readOnly = true)
        public com.jeevantech.payroll.dto.response.auth.ValidateResetTokenResponse validateResetToken(String resetToken) {
                log.info("Validating password reset token");

                // Find token
                com.jeevantech.payroll.entity.auth.PasswordResetToken token = 
                        passwordResetTokenRepository.findByToken(resetToken)
                                .orElseThrow(() -> new InvalidCredentialsException("Invalid or expired reset token"));

                // Calculate remaining seconds
                LocalDateTime now = LocalDateTime.now();
                long remainingSeconds = 0;
                
                if (!token.isExpired()) {
                        remainingSeconds = java.time.Duration.between(now, token.getExpiresAt()).getSeconds();
                        // Ensure we don't return negative values
                        remainingSeconds = Math.max(0, remainingSeconds);
                }

                // Build response based on token state
                String message;
                if (token.getUsed()) {
                        message = "This reset token has already been used";
                } else if (token.isExpired()) {
                        message = "This reset token has expired. Please request a new one.";
                } else {
                        message = "Token is valid";
                }

                return com.jeevantech.payroll.dto.response.auth.ValidateResetTokenResponse.builder()
                                .isValid(token.isValid())
                                .isExpired(token.isExpired())
                                .isUsed(token.getUsed())
                                .remainingSeconds(remainingSeconds)
                                .message(message)
                                .build();
        }

        @Transactional
        public com.jeevantech.payroll.dto.response.auth.TokenRefreshResponse refreshToken(String refreshToken) {
                log.info("Token refresh attempt");

                // Validate refresh token signature and expiry
                if (!tokenProvider.validateToken(refreshToken) || !tokenProvider.validateRefreshToken(refreshToken)) {
                        throw new InvalidCredentialsException("Invalid or expired refresh token");
                }

                // Extract user information from refresh token
                String username = tokenProvider.getUsernameFromToken(refreshToken);
                Long userId = tokenProvider.getUserIdFromToken(refreshToken);

                // ── Session Version Check on Refresh ──────────────────────────
                // Reject the refresh if the version in the token no longer matches
                // the DB version (i.e. user logged in on another device since this token was issued)
                Integer tokenVersion = tokenProvider.getSessionVersionFromToken(refreshToken);
                Integer dbVersion = userRepository.findSessionVersionByUserId(Math.toIntExact(userId)).orElse(null);

                if (tokenVersion == null || !tokenVersion.equals(dbVersion)) {
                        log.warn("Refresh token rejected due to session version mismatch for userId={}", userId);
                        throw new InvalidCredentialsException("SESSION_INVALIDATED");
                }
                // ──────────────────────────────────────────────────────────────

                // Load user details
                AuthUser user = userRepository.findByUsername(username)
                                .orElseThrow(() -> new ResourceNotFoundException("User", "username", username));

                if (!user.getIsActive()) {
                        throw new InvalidCredentialsException("User account is inactive");
                }

                // Load user with authorities
                UserPrincipal userPrincipal = (UserPrincipal) userDetailsService.loadUserByUsername(username);

                // Create authentication object
                Authentication authentication = new UsernamePasswordAuthenticationToken(
                                userPrincipal,
                                null,
                                userPrincipal.getAuthorities());

                // Issue new tokens carrying the same (still-valid) session version
                String newAccessToken = tokenProvider.generateAccessToken(
                                userPrincipal.getUsername(),
                                userPrincipal.getUserId().longValue(),
                                userPrincipal.getEmpNo(),
                                authentication,
                                dbVersion);
                String newRefreshToken = tokenProvider.generateRefreshToken(username, userId, dbVersion);

                return com.jeevantech.payroll.dto.response.auth.TokenRefreshResponse.builder()
                                .accessToken(newAccessToken)
                                .refreshToken(newRefreshToken)
                                .tokenType("Bearer")
                                .expiresIn(tokenProvider.getAccessTokenExpirationMs() / 1000)
                                .refreshExpiresIn(tokenProvider.getRefreshTokenExpirationMs() / 1000)
                                .build();
        }

        private void savePasswordHistory(AuthUser user, String passwordHash) {
                AuthPasswordHistory history = AuthPasswordHistory.builder()
                                .user(user)
                                .passwordHash(passwordHash)
                                .changedAt(LocalDateTime.now())
                                .build();
                passwordHistoryRepository.save(history);
        }

        /**
         * Check if password has been used recently in password history
         * @param user the user
         * @param newPassword the new password to check
         * @throws InvalidPasswordException if password was used recently
         */
        private void checkPasswordHistory(AuthUser user, String newPassword) {
                List<AuthPasswordHistory> history = passwordHistoryRepository
                                .findTopNByUserId(user.getUserId(), passwordHistoryCount);

                for (AuthPasswordHistory passwordHistory : history) {
                        if (passwordEncoder.matches(newPassword, passwordHistory.getPasswordHash())) {
                                throw new InvalidPasswordException(
                                                "Password has been used recently. Please choose a different password");
                        }
                }
        }

        @Transactional(readOnly = true)
        public com.jeevantech.payroll.dto.response.auth.UserResponse getCurrentUser() {
                Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
                String username = authentication.getName();

                AuthUser user = userRepository.findByUsername(username)
                                .orElseThrow(() -> new ResourceNotFoundException("User", "username", username));

                List<String> roles = user.getRoles().stream()
                                .map(AuthRole::getRoleCode)
                                .collect(java.util.stream.Collectors.toList());

                return com.jeevantech.payroll.dto.response.auth.UserResponse.builder()
                                .userId(user.getUserId())
                                .empNo(user.getEmpNo())
                                .userType(user.getUserType())
                                .supportLevel(user.getSupportLevel())
                                .fullName(user.getFullName())
                                .username(user.getUsername())
                                .isActive(user.getIsActive())
                                .employeePhotoId(user.getEmployee() != null
                                                ? fileStorageService.toPresignedUrl(user.getEmployee().getPhoto())
                                                : null)
                                .lastLoginAt(user.getLastLoginAt())
                                .forcePwChange(user.getForcePwChange())
                                .roles(roles)
                                .build();
        }
}
