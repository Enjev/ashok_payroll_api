package com.jeevantech.payroll.controller.auth;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.auth.AssignPermissionRequest;
import com.jeevantech.payroll.dto.request.auth.RoleRequest;
import com.jeevantech.payroll.dto.request.auth.UpdateRolePermissionRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.auth.PermissionResponse;
import com.jeevantech.payroll.dto.response.auth.RoleResponse;
import com.jeevantech.payroll.service.auth.RoleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Role Management", description = "Role and role-permission management APIs")
public class RoleController {

    private final RoleService roleService;

    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get all roles", description = "Retrieve all roles")
    public ResponseEntity<ApiResponse<List<RoleResponse>>> getAllRoles() {
        List<RoleResponse> roles = roleService.getAllRoles();
        return ResponseEntity.ok(ApiResponse.success(roles));
    }

    @GetMapping("/roles/{roleId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get role by ID", description = "Retrieve a specific role with its permissions")
    public ResponseEntity<ApiResponse<RoleResponse>> getRoleById(
            @Parameter(description = "Role ID") @PathVariable Integer roleId) {
        RoleResponse role = roleService.getRoleById(roleId);
        return ResponseEntity.ok(ApiResponse.success(role));
    }

    @PostMapping("/roles")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:CREATE')")
    @Operation(summary = "Create role", description = "Create a new role")
    public ResponseEntity<ApiResponse<RoleResponse>> createRole(
            @Valid @RequestBody RoleRequest request) {
        RoleResponse role = roleService.createOrUpdateRole(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Role created successfully", role));
    }

    @PutMapping("/roles/{roleId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:UPDATE')")
    @Operation(summary = "Update role", description = "Update an existing role")
    public ResponseEntity<ApiResponse<RoleResponse>> updateRole(
            @Parameter(description = "Role ID") @PathVariable Integer roleId,
            @Valid @RequestBody RoleRequest request) {
        request.setRoleId(roleId);
        RoleResponse role = roleService.createOrUpdateRole(request);
        return ResponseEntity.ok(ApiResponse.success("Role updated successfully", role));
    }

    @DeleteMapping("/roles/{roleId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:DELETE')")
    @Operation(summary = "Delete role", description = "Delete a role")
    public ResponseEntity<ApiResponse<Void>> deleteRole(
            @Parameter(description = "Role ID") @PathVariable Integer roleId) {
        roleService.deleteRole(roleId);
        return ResponseEntity.ok(ApiResponse.success("Role deleted successfully", null));
    }

    @GetMapping("/roles/search")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Roles", description = "Search roles with pagination")
    public ResponseEntity<ApiResponse<Map<String, Object>>> searchRoles(
            @Parameter(description = "Search term for role code or name") @RequestParam(required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "roleCode") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {

        org.springframework.data.domain.Sort sort = sortDir.equalsIgnoreCase("desc")
                ? org.springframework.data.domain.Sort.by(sortBy).descending()
                : org.springframework.data.domain.Sort.by(sortBy).ascending();

        org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(page, PaginationConfig.capSize(size), sort);

        Page<RoleResponse> roles = roleService.searchRoles(searchTerm, pageable);

        Map<String, Object> response = new HashMap<>();
        response.put("content", roles.getContent());
        response.put("totalElements", roles.getTotalElements());
        response.put("totalPages", roles.getTotalPages());
        response.put("currentPage", roles.getNumber());
        response.put("pageSize", roles.getSize());

        return ResponseEntity.ok(ApiResponse.success(response));
    }

    // ===== Role Permission Management =====

    @GetMapping("/roles/{roleId}/permissions")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get permissions for a role", description = "Retrieve all permissions assigned to a specific role")
    public ResponseEntity<ApiResponse<List<PermissionResponse>>> getPermissionsForRole(
            @Parameter(description = "Role ID") @PathVariable Integer roleId) {
        List<PermissionResponse> permissions = roleService.getPermissionsForRole(roleId);
        return ResponseEntity.ok(ApiResponse.success(permissions));
    }

    @PutMapping("/roles/{roleId}/permissions/{permId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:UPDATE')")
    @Operation(summary = "Update role permission", description = "Grant or revoke a permission for a role")
    public ResponseEntity<ApiResponse<Void>> updateRolePermission(
            @Parameter(description = "Role ID") @PathVariable Integer roleId,
            @Parameter(description = "Permission ID") @PathVariable Integer permId,
            @RequestParam(name = "grant") boolean grant) {
        roleService.updateRolePermission(roleId, permId, grant);
        String msg = grant ? "Permission granted to role" : "Permission revoked from role";
        return ResponseEntity.ok(ApiResponse.success(msg, null));
    }

    @PostMapping("/roles/{roleId}/permissions")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:CREATE')")
    @Operation(summary = "Assign permissions to role", description = "Assign one or more permissions to a role")
    public ResponseEntity<ApiResponse<Void>> assignPermissionsToRole(
            @Parameter(description = "Role ID") @PathVariable Integer roleId,
            @Valid @RequestBody AssignPermissionRequest request) {
        roleService.assignPermissionsToRole(roleId, request);
        return ResponseEntity.ok(ApiResponse.success("Permissions assigned successfully", null));
    }

    // ===== Role Permission Matrix (Legacy UI support) =====

    @PostMapping("/getAllRolesPermissions")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get all role-permission mappings (Legacy)", description = "Legacy endpoint for fetching role-permission matrix with pagination")
    public ResponseEntity<Map<String, Object>> getAllRolesPermissionsLegacy(
            @RequestBody(required = false) Map<String, Object> request) {

        String searchTerm = null;
        int page = 0;
        int size = 10;

        if (request != null) {
            if (request.containsKey("search") && request.get("search") instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> search = (Map<String, Object>) request.get("search");
                Object term = search.get("searchTerm");
                if (term instanceof String) {
                    searchTerm = (String) term;
                }
            }
            if (request.containsKey("gridProperties") && request.get("gridProperties") instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> gridProps = (Map<String, Object>) request.get("gridProperties");
                Object pageNumber = gridProps.get("pageNumber");
                Object pageSize = gridProps.get("pageSize");
                if (pageNumber instanceof Number) {
                    page = ((Number) pageNumber).intValue() - 1;
                }
                if (pageSize instanceof Number) {
                    size = ((Number) pageSize).intValue();
                }
            }
        }

        Page<Map<String, Object>> result = roleService.getRolePermissions(searchTerm, page, PaginationConfig.capSize(size));

        Map<String, Object> pageData = new HashMap<>();
        pageData.put("pageNumber", result.getNumber() + 1);
        pageData.put("total", result.getTotalElements());

        Map<String, Object> data = new HashMap<>();
        data.put("result", result.getContent());
        data.put("pageData", pageData);

        Map<String, Object> response = new HashMap<>();
        response.put("status", true);
        response.put("data", data);

        return ResponseEntity.ok(response);
    }

    @PostMapping("/updateRolePermission")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:CREATE')")
    @Operation(summary = "Update role permission (Legacy)", description = "Legacy endpoint for granting or revoking a permission for a role")
    public ResponseEntity<Map<String, Object>> updateRolePermissionLegacy(
            @Valid @RequestBody UpdateRolePermissionRequest request) {

        roleService.updateRolePermission(request);

        Map<String, Object> response = new HashMap<>();
        response.put("status", true);
        response.put("message", "Role permission updated successfully");

        return ResponseEntity.ok(response);
    }
}
