package com.jeevantech.payroll.controller.auth;

import com.jeevantech.payroll.util.ClientIp;
import com.jeevantech.payroll.audit.LoginEventLog;
import com.jeevantech.payroll.dto.request.auth.ChangePasswordRequest;
import com.jeevantech.payroll.dto.request.auth.LoginRequest;
import com.jeevantech.payroll.dto.request.auth.SignupRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.auth.LoginResponse;
import com.jeevantech.payroll.exception.InvalidCredentialsException;
import com.jeevantech.payroll.security.JwtTokenProvider;
import com.jeevantech.payroll.service.auth.AuthService;
import com.jeevantech.payroll.service.system.RateLimitService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Authentication", description = "Authentication management APIs")
public class AuthController {

    private final AuthService authService;
    private final RateLimitService rateLimitService;
    private final LoginEventLog loginEventLog;
    private final JwtTokenProvider tokenProvider;

    @PostMapping("/login")
    @Operation(summary = "User login", description = "Authenticate user and get JWT token")
    public ResponseEntity<ApiResponse<LoginResponse>> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest) {
        // Rate limit check — always enforced; disable via app.security.rate-limit.enabled=false in env if needed
        rateLimitService.checkLoginRateLimit(getClientIP(httpRequest));

        LoginResponse response;
        try {
            response = authService.login(request);
        } catch (AuthenticationException | InvalidCredentialsException ex) {
            loginEventLog.loginFailed(request.getUsername());
            throw ex;
        }
        String message = Boolean.TRUE.equals(response.getRequires2Fa()) 
                ? "OTP sent to your email. Please verify." 
                : "Login successful";
        return ResponseEntity.ok(ApiResponse.success(message, response));
    }

    @PostMapping("/verify-2fa")
    @Operation(summary = "Verify 2FA OTP", description = "Verify OTP to complete login")
    public ResponseEntity<ApiResponse<LoginResponse>> verify2Fa(
            @Valid @RequestBody com.jeevantech.payroll.dto.request.auth.VerifyOtpRequest request) {
        
        LoginResponse response;
        try {
            response = authService.verifyOtp(request);
        } catch (InvalidCredentialsException ex) {
            loginEventLog.loginFailed(otpUsername(request.getTempAuthToken()));
            throw ex;
        }
        return ResponseEntity.ok(ApiResponse.success("Login successful", response));
    }

    private String otpUsername(String tempAuthToken) {
        return tokenProvider.validateToken(tempAuthToken)
                ? tokenProvider.getUsernameFromToken(tempAuthToken)
                : "(invalid token)";
    }

    @PostMapping("/resend-2fa")
    @Operation(summary = "Resend 2FA OTP", description = "Resend a new OTP to the user's email")
    public ResponseEntity<ApiResponse<LoginResponse>> resend2Fa(
            @Valid @RequestBody com.jeevantech.payroll.dto.request.auth.ResendOtpRequest request,
            HttpServletRequest httpRequest) {
        rateLimitService.checkLoginRateLimit(getClientIP(httpRequest));
        LoginResponse response = authService.resendOtp(request);
        return ResponseEntity.ok(ApiResponse.success("A new OTP has been sent to your email.", response));
    }

    @PostMapping("/signup")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:CREATE')")
    @SecurityRequirement(name = "Bearer Authentication")
    @Operation(summary = "Create new user", description = "Create a new user account (Admin only)")
    public ResponseEntity<ApiResponse<Void>> signup(
            @Valid @RequestBody SignupRequest request,
            HttpServletRequest httpRequest) {
        // Rate limit check
        rateLimitService.checkRegisterRateLimit(getClientIP(httpRequest));

        authService.signup(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("User created successfully", null));
    }

    @PostMapping("/change-password")
    @SecurityRequirement(name = "Bearer Authentication")
    @Operation(summary = "Change password", description = "Change password for authenticated user")
    public ResponseEntity<ApiResponse<Void>> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(request);
        return ResponseEntity.ok(ApiResponse.success("Password changed successfully", null));
    }

    @PostMapping("/forgot-password")
    @Operation(summary = "Forgot password", description = "Initiate password reset flow (sends email)")
    public ResponseEntity<ApiResponse<Void>> forgotPassword(
            @Valid @RequestBody com.jeevantech.payroll.dto.request.auth.ForgotPasswordRequest request,
            HttpServletRequest httpRequest) {
        // Rate limit check
        rateLimitService.checkPasswordResetRateLimit(getClientIP(httpRequest));

        authService.forgotPassword(request.getEmail());
        return ResponseEntity.ok(ApiResponse.success(
                "If an account exists with this email, a password reset link will be sent.", null));
    }

    @GetMapping("/validate-reset-token")
    @Operation(summary = "Validate password reset token", 
               description = "Check if a password reset token is valid and get remaining time")
    public ResponseEntity<ApiResponse<com.jeevantech.payroll.dto.response.auth.ValidateResetTokenResponse>> validateResetToken(
            @RequestParam("token") String token,
            HttpServletRequest httpRequest) {
        // Rate limit check to prevent token enumeration attacks
        rateLimitService.checkPasswordResetRateLimit(getClientIP(httpRequest));
        
        com.jeevantech.payroll.dto.response.auth.ValidateResetTokenResponse response = 
                authService.validateResetToken(token);
        return ResponseEntity.ok(ApiResponse.success("Token validation completed", response));
    }

    @PostMapping("/reset-password")
    @Operation(summary = "Reset password", description = "Complete password reset with token")
    public ResponseEntity<ApiResponse<Void>> resetPassword(
            @Valid @RequestBody com.jeevantech.payroll.dto.request.auth.ResetPasswordRequest request) {
        authService.resetPassword(request.getResetToken(), request.getNewPassword());
        return ResponseEntity.ok(ApiResponse.success("Password reset successfully", null));
    }

    @PostMapping("/refresh")
    @Operation(summary = "Refresh access token", description = "Get new access token using refresh token")
    public ResponseEntity<ApiResponse<com.jeevantech.payroll.dto.response.auth.TokenRefreshResponse>> refreshToken(
            @Valid @RequestBody com.jeevantech.payroll.dto.request.auth.RefreshTokenRequest request) {
        com.jeevantech.payroll.dto.response.auth.TokenRefreshResponse response = authService.refreshToken(request.getRefreshToken());
        return ResponseEntity.ok(ApiResponse.success("Token refreshed successfully", response));
    }

    @PostMapping("/logout")
    @SecurityRequirement(name = "Bearer Authentication")
    @Operation(summary = "Logout user", description = "Explicitly log out the user and free the active session")
    public ResponseEntity<ApiResponse<Void>> logout(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof com.jeevantech.payroll.security.UserPrincipal) {
            com.jeevantech.payroll.security.UserPrincipal principal = (com.jeevantech.payroll.security.UserPrincipal) authentication.getPrincipal();
            authService.logout(principal.getUserId());
        }
        return ResponseEntity.ok(ApiResponse.success("Logged out successfully", null));
    }

    @GetMapping("/me")
    @SecurityRequirement(name = "Bearer Authentication")
    @Operation(summary = "Get current user", description = "Get details of the currently authenticated user")
    public ResponseEntity<ApiResponse<com.jeevantech.payroll.dto.response.auth.UserResponse>> getCurrentUser() {
        com.jeevantech.payroll.dto.response.auth.UserResponse response = authService.getCurrentUser();
        return ResponseEntity.ok(ApiResponse.success("User details fetched successfully", response));
    }

    /**
     * Extract client IP address, handling proxy headers.
     */
    private String getClientIP(HttpServletRequest request) {
        return ClientIp.of(request);
    }
}
