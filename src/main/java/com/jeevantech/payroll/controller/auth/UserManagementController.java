package com.jeevantech.payroll.controller.auth;

import com.jeevantech.payroll.dto.request.auth.AssignRoleRequest;
import com.jeevantech.payroll.dto.request.auth.CreateUserRequest;
import com.jeevantech.payroll.dto.request.auth.UpdateUserRequest;
import com.jeevantech.payroll.dto.request.auth.AdminResetPasswordRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.auth.PermissionResponse;
import com.jeevantech.payroll.dto.response.auth.UserResponse;
import com.jeevantech.payroll.dto.response.view.ViewEmployeeResponse;
import com.jeevantech.payroll.exception.EmployeeNotFoundException;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.service.employee.EmployeeService;
import com.jeevantech.payroll.service.auth.UserManagementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "User Management", description = "User account management APIs")
public class UserManagementController {

    private final UserManagementService userManagementService;
    private final EmployeeService employeeService;
    private final AuthUserRepository authUserRepository;

    @GetMapping("/users/profile")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Get current user profile", description = "Retrieve profile details of the logged in user")
    public ResponseEntity<ApiResponse<ViewEmployeeResponse>> getMyProfile(java.security.Principal principal) {
        String username = principal.getName();
        String empNo = authUserRepository.findByUsername(username)
                .map(com.jeevantech.payroll.entity.auth.AuthUser::getEmpNo)
                .orElseThrow(() -> new EmployeeNotFoundException(username, "username"));

        ViewEmployeeResponse employeeView = employeeService.getEmployeeView(empNo);

        return ResponseEntity.ok(ApiResponse.success(employeeView));
    }

    @GetMapping("/users")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get all users", description = "Retrieve all user accounts")
    public ResponseEntity<ApiResponse<List<UserResponse>>> getAllUsers() {
        List<UserResponse> users = userManagementService.getAllUsers();
        return ResponseEntity.ok(ApiResponse.success(users));
    }

    @GetMapping("/users/check-username")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Check username availability", description = "Check if a username is already taken")
    public ResponseEntity<ApiResponse<Boolean>> checkUsername(
            @Parameter(description = "Username to check") @RequestParam String username) {
        boolean available = userManagementService.isUsernameAvailable(username);
        return ResponseEntity.ok(ApiResponse.success(available));
    }

    @GetMapping("/users/{userId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get user by ID", description = "Retrieve a specific user by ID")
    public ResponseEntity<ApiResponse<UserResponse>> getUserById(
            @Parameter(description = "User ID") @PathVariable Integer userId) {
        UserResponse user = userManagementService.getUserById(userId);
        return ResponseEntity.ok(ApiResponse.success(user));
    }

    @PostMapping("/users")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:CREATE')")
    @Operation(summary = "Create user", description = "Create a new user account linked to an employee")
    public ResponseEntity<ApiResponse<UserResponse>> createUser(
            @Valid @RequestBody CreateUserRequest request) {
        UserResponse user = userManagementService.createUser(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("User created successfully", user));
    }

    @PutMapping("/users/{userId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:UPDATE')")
    @Operation(summary = "Update user", description = "Update an existing user account")
    public ResponseEntity<ApiResponse<UserResponse>> updateUser(
            @Parameter(description = "User ID") @PathVariable Integer userId,
            @Valid @RequestBody UpdateUserRequest request) {
        UserResponse user = userManagementService.updateUser(userId, request);
        return ResponseEntity.ok(ApiResponse.success("User updated successfully", user));
    }

    @PostMapping("/users/{userId}/password")
    @PreAuthorize("hasAuthority('EMPLOYEE:PASSWORD_UPDATE')")
    @Operation(summary = "Reset user password (Admin)", description = "Admin can reset a user's password")
    public ResponseEntity<ApiResponse<Void>> resetUserPassword(
            @Parameter(description = "User ID") @PathVariable Integer userId,
            @Valid @RequestBody AdminResetPasswordRequest request) {
        userManagementService.resetUserPassword(userId, request);
        return ResponseEntity.ok(ApiResponse.success("User password reset successfully", null));
    }

    @PostMapping("/users/{userId}/roles")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:UPDATE')")
    @Operation(summary = "Assign roles to user", description = "Assign one or more roles to a user")
    public ResponseEntity<ApiResponse<Void>> assignRolesToUser(
            @Parameter(description = "User ID") @PathVariable Integer userId,
            @Valid @RequestBody AssignRoleRequest request) {
        userManagementService.assignRolesToUser(userId, request);
        return ResponseEntity.ok(ApiResponse.success("Roles assigned successfully", null));
    }

    @GetMapping("/users/{userId}/permissions")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL') or principal.userId == #userId")
    @Operation(summary = "Get user permissions", description = "Get all effective permissions for a user (aggregated from roles)")
    public ResponseEntity<ApiResponse<List<PermissionResponse>>> getUserPermissions(
            @Parameter(description = "User ID") @PathVariable Integer userId) {
        List<PermissionResponse> permissions = userManagementService.getUserPermissions(userId);
        return ResponseEntity.ok(ApiResponse.success(permissions));
    }

    @PostMapping("/users/{userId}/unlock-otp")
    @PreAuthorize("hasAnyAuthority('WEBSITE_SETTINGS:UPDATE', 'LOGIN_UNLOCK:UPDATE')")
    @Operation(summary = "Unlock user OTP lockout (Admin)", description = "Clear OTP lockout and reset failed attempt count for a user")
    public ResponseEntity<ApiResponse<Void>> unlockOtp(
            @Parameter(description = "User ID") @PathVariable Integer userId) {
        userManagementService.unlockOtp(userId);
        return ResponseEntity.ok(ApiResponse.success("User OTP lockout cleared successfully", null));
    }
}
