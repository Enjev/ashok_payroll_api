package com.jeevantech.payroll.controller.auth;

import com.jeevantech.payroll.dto.request.auth.PermissionRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.auth.PermissionResponse;
import com.jeevantech.payroll.service.auth.AuthPermissionService;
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
@Tag(name = "Auth Permission Management", description = "Auth permission (system privilege) management APIs")
public class AuthPermissionController {

    private final AuthPermissionService authPermissionService;

    @GetMapping("/permissions")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get all permissions", description = "Retrieve all auth permissions with optional group filter")
    public ResponseEntity<ApiResponse<List<PermissionResponse>>> getAllPermissions(
            @Parameter(description = "Filter by permission group") @RequestParam(required = false) String permGroup) {
        List<PermissionResponse> permissions = authPermissionService.getAllPermissions(permGroup);
        return ResponseEntity.ok(ApiResponse.success(permissions));
    }

    @GetMapping("/permissions/{permId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get permission by ID", description = "Retrieve a specific auth permission by ID")
    public ResponseEntity<ApiResponse<PermissionResponse>> getPermissionById(
            @Parameter(description = "Permission ID") @PathVariable Integer permId) {
        PermissionResponse permission = authPermissionService.getPermissionById(permId);
        return ResponseEntity.ok(ApiResponse.success(permission));
    }

    @PostMapping("/permissions")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:CREATE')")
    @Operation(summary = "Create permission", description = "Create a new auth permission")
    public ResponseEntity<ApiResponse<PermissionResponse>> createPermission(
            @Valid @RequestBody PermissionRequest request) {
        PermissionResponse permission = authPermissionService.createOrUpdatePermission(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Permission created successfully", permission));
    }

    @PutMapping("/permissions/{permId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:UPDATE')")
    @Operation(summary = "Update permission", description = "Update an existing auth permission")
    public ResponseEntity<ApiResponse<PermissionResponse>> updatePermission(
            @Parameter(description = "Permission ID") @PathVariable Integer permId,
            @Valid @RequestBody PermissionRequest request) {
        request.setPermId(permId);
        PermissionResponse permission = authPermissionService.createOrUpdatePermission(request);
        return ResponseEntity.ok(ApiResponse.success("Permission updated successfully", permission));
    }

    @DeleteMapping("/permissions/{permId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:DELETE')")
    @Operation(summary = "Delete permission", description = "Delete an auth permission")
    public ResponseEntity<ApiResponse<Void>> deletePermission(
            @Parameter(description = "Permission ID") @PathVariable Integer permId) {
        authPermissionService.deletePermission(permId);
        return ResponseEntity.ok(ApiResponse.success("Permission deleted successfully", null));
    }
}
