package com.jeevantech.payroll.controller.auth;

import com.jeevantech.payroll.dto.request.auth.AdminResetPasswordRequest;
import com.jeevantech.payroll.dto.request.auth.CreateSupportAccountRequest;
import com.jeevantech.payroll.dto.request.auth.UpdateSupportAccountRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.auth.SupportAccountResponse;
import com.jeevantech.payroll.security.UserPrincipal;
import com.jeevantech.payroll.service.auth.SupportAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Guarded by the account itself rather than a permission: a permission or role code could be granted
 * to a company user from the role screens, and these must stay with our team.
 */
@RestController
@RequestMapping("/api/v1/support/accounts")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@PreAuthorize("principal.fullSupport")
@Tag(name = "Support Accounts", description = "Logins of the support team (full support only)")
public class SupportAccountController {

    private final SupportAccountService supportAccountService;

    @GetMapping
    @Operation(summary = "List support accounts")
    public ResponseEntity<ApiResponse<List<SupportAccountResponse>>> list() {
        return ResponseEntity.ok(ApiResponse.success(supportAccountService.list()));
    }

    @PostMapping
    @Operation(summary = "Create support account", description = "The password must be changed at first login")
    public ResponseEntity<ApiResponse<SupportAccountResponse>> create(
            @Valid @RequestBody CreateSupportAccountRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Support account created", supportAccountService.create(request)));
    }

    @PutMapping("/{userId}")
    @Operation(summary = "Update support account", description = "Name, email, level, or switch it off")
    public ResponseEntity<ApiResponse<SupportAccountResponse>> update(
            @PathVariable Integer userId,
            @Valid @RequestBody UpdateSupportAccountRequest request,
            @AuthenticationPrincipal UserPrincipal caller) {
        return ResponseEntity.ok(ApiResponse.success("Support account updated",
                supportAccountService.update(userId, request, caller.getUserId())));
    }

    @PostMapping("/{userId}/password")
    @Operation(summary = "Reset a support account's password")
    public ResponseEntity<ApiResponse<Void>> resetPassword(
            @PathVariable Integer userId,
            @Valid @RequestBody AdminResetPasswordRequest request) {
        supportAccountService.resetPassword(userId, request.getNewPassword());
        return ResponseEntity.ok(ApiResponse.success("Password reset", null));
    }
}
