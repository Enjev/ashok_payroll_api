package com.jeevantech.payroll.controller.auth;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.auth.AccessRoleRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.auth.AccessRoleResponse;
import com.jeevantech.payroll.service.auth.AccessRoleService;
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
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Access Role Management", description = "Access role management APIs")
public class AccessRoleController {

    private final AccessRoleService accessRoleService;

    @GetMapping("/access-roles")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get all access roles", description = "Retrieve all access roles with pagination and search")
    public ResponseEntity<ApiResponse<Page<AccessRoleResponse>>> getAllAccessRoles(
            @Parameter(description = "Search term") @RequestParam(required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "10") int size) {
        Page<AccessRoleResponse> accessRoles = accessRoleService.getAllAccessRoles(searchTerm, page, PaginationConfig.capSize(size));
        return ResponseEntity.ok(ApiResponse.success(accessRoles));
    }

    @GetMapping("/access-roles/{accessId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get access role by ID", description = "Retrieve a specific access role by ID")
    public ResponseEntity<ApiResponse<AccessRoleResponse>> getAccessRoleById(
            @Parameter(description = "Access Role ID") @PathVariable Integer accessId) {
        AccessRoleResponse accessRole = accessRoleService.getAccessRoleById(accessId);
        return ResponseEntity.ok(ApiResponse.success(accessRole));
    }

    @PostMapping("/access-roles")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:CREATE')")
    @Operation(summary = "Create access role", description = "Create a new access role")
    public ResponseEntity<ApiResponse<AccessRoleResponse>> createAccessRole(
            @Valid @RequestBody AccessRoleRequest request) {
        AccessRoleResponse accessRole = accessRoleService.createOrUpdateAccessRole(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Access role created successfully", accessRole));
    }

    @PutMapping("/access-roles/{accessId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:UPDATE')")
    @Operation(summary = "Update access role", description = "Update an existing access role")
    public ResponseEntity<ApiResponse<AccessRoleResponse>> updateAccessRole(
            @Parameter(description = "Access Role ID") @PathVariable Integer accessId,
            @Valid @RequestBody AccessRoleRequest request) {
        request.setAccessRoleId(accessId);
        AccessRoleResponse accessRole = accessRoleService.createOrUpdateAccessRole(request);
        return ResponseEntity.ok(ApiResponse.success("Access role updated successfully", accessRole));
    }

    @DeleteMapping("/access-roles/{accessId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:DELETE')")
    @Operation(summary = "Delete access role", description = "Delete an access role")
    public ResponseEntity<ApiResponse<Void>> deleteAccessRole(
            @Parameter(description = "Access Role ID") @PathVariable Integer accessId) {
        accessRoleService.deleteAccessRole(accessId);
        return ResponseEntity.ok(ApiResponse.success("Access role deleted successfully", null));
    }

    // ===== Legacy Access Role Endpoints (for frontend compatibility) =====

    @Tag(name = "Access Role Management (Legacy)")
    @PostMapping("/getAllAccessRoles")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get all access roles (Legacy)", description = "Legacy endpoint for getting all access roles with pagination")
    public ResponseEntity<Map<String, Object>> getAllAccessRolesLegacy(
            @RequestBody(required = false) Map<String, Object> request) {
        String searchTerm = null;
        int page = 0;
        int size = 10;

        if (request != null) {
            if (request.containsKey("search") && request.get("search") instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> search = (Map<String, Object>) request.get("search");
                if (search.containsKey("searchTerm")) {
                    searchTerm = (String) search.get("searchTerm");
                }
            }
            if (request.containsKey("gridProperties") && request.get("gridProperties") instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> gridProps = (Map<String, Object>) request.get("gridProperties");
                if (gridProps.containsKey("pageNumber")) {
                    page = ((Number) gridProps.get("pageNumber")).intValue() - 1;
                }
                if (gridProps.containsKey("pageSize")) {
                    size = ((Number) gridProps.get("pageSize")).intValue();
                }
            }
        }

        Page<AccessRoleResponse> result = accessRoleService.getAllAccessRoles(searchTerm, page, PaginationConfig.capSize(size));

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

    @Tag(name = "Access Role Management (Legacy)")
    @PostMapping("/insertAccessRole")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:CREATE')")
    @Operation(summary = "Create access role (Legacy)", description = "Legacy endpoint for creating access role")
    public ResponseEntity<Map<String, Object>> insertAccessRole(
            @RequestBody Map<String, Object> request) {
        AccessRoleRequest accessRoleRequest = AccessRoleRequest
                .builder()
                .accessRoleName((String) request.get("accessRoleName"))
                .roleId(((Number) request.get("roleId")).intValue())
                .isActive(((Number) request.getOrDefault("status", 1)).intValue() == 1)
                .build();

        AccessRoleResponse accessRole = accessRoleService.createOrUpdateAccessRole(accessRoleRequest);

        Map<String, Object> response = new HashMap<>();
        response.put("status", true);
        response.put("message", "Access role created successfully");
        response.put("data", accessRole);

        return ResponseEntity.ok(response);
    }

    @Tag(name = "Access Role Management (Legacy)")
    @PostMapping("/updateAccessRole")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:CREATE')")
    @Operation(summary = "Update access role (Legacy)", description = "Legacy endpoint for updating access role")
    public ResponseEntity<Map<String, Object>> updateAccessRoleLegacy(
            @RequestBody Map<String, Object> request) {
        Integer accessRoleId = null;
        if (request.containsKey("accessRoleId")) {
            accessRoleId = ((Number) request.get("accessRoleId")).intValue();
        } else if (request.containsKey("accessId")) {
            accessRoleId = ((Number) request.get("accessId")).intValue();
        }

        if (accessRoleId == null) {
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("status", false);
            errorResponse.put("errmessage", "Access role ID is required for update");
            return ResponseEntity.badRequest().body(errorResponse);
        }

        AccessRoleRequest accessRoleRequest = AccessRoleRequest.builder()
                .accessRoleId(accessRoleId)
                .accessRoleName((String) request.get("accessRoleName"))
                .roleId(((Number) request.get("roleId")).intValue())
                .isActive(((Number) request.getOrDefault("status", 1)).intValue() == 1)
                .build();

        AccessRoleResponse accessRole = accessRoleService.createOrUpdateAccessRole(accessRoleRequest);

        Map<String, Object> response = new HashMap<>();
        response.put("status", true);
        response.put("message", "Access role updated successfully");
        response.put("data", accessRole);

        return ResponseEntity.ok(response);
    }

    @Tag(name = "Access Role Management (Legacy)")
    @PostMapping("/deleteAccessRole")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:CREATE')")
    @Operation(summary = "Delete access role (Legacy)", description = "Legacy endpoint for deleting access role")
    public ResponseEntity<Map<String, Object>> deleteAccessRoleLegacy(
            @RequestBody Map<String, Object> request) {
        Integer accessRoleId = null;
        if (request.containsKey("accessRoleId")) {
            accessRoleId = ((Number) request.get("accessRoleId")).intValue();
        } else if (request.containsKey("accessId")) {
            accessRoleId = ((Number) request.get("accessId")).intValue();
        }

        if (accessRoleId == null) {
            Map<String, Object> errorResponse = new HashMap<>();
            errorResponse.put("status", false);
            errorResponse.put("errmessage", "Access role ID is required");
            return ResponseEntity.badRequest().body(errorResponse);
        }

        accessRoleService.deleteAccessRole(accessRoleId);

        Map<String, Object> response = new HashMap<>();
        response.put("status", true);
        response.put("message", "Access role deleted successfully");

        return ResponseEntity.ok(response);
    }
}
