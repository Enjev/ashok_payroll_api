package com.jeevantech.payroll.controller.auth;

import com.jeevantech.payroll.dto.request.auth.RoleSyncBundle;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.auth.RoleSyncApplyResponse;
import com.jeevantech.payroll.dto.response.auth.RoleSyncPreviewResponse;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.service.auth.RolePermissionSyncService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Export roles and their grants from one environment and import them into another. Gated by the same
 * {@code WEBSITE_SETTINGS} operations as the role matrix itself.
 */
@RestController
@RequestMapping("/api/v1/role-sync")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Role Sync", description = "Export and import roles and permissions between environments")
public class RolePermissionSyncController {

    private static final String ROLE_PREFIX = "ROLE_";

    private final RolePermissionSyncService syncService;

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Download roles and their permissions as a JSON file",
            description = "Optionally limit to role codes with ?roles=A,B. Users and assignments are never included.")
    public ResponseEntity<byte[]> export(@RequestParam(value = "roles", required = false) String roles,
            Authentication authentication) {
        List<String> codes = roles == null || roles.isBlank()
                ? List.of()
                : Arrays.stream(roles.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        RoleSyncBundle bundle = syncService.export(codes, authentication.getName());
        String env = bundle.source() == null || bundle.source().env() == null ? "env" : bundle.source().env();
        String filename = "role-permissions-" + env.replaceAll("[^A-Za-z0-9_-]", "") + "-"
                + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + ".json";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.APPLICATION_JSON)
                .body(syncService.toJson(bundle));
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:CREATE')")
    @Operation(summary = "Preview an import without changing anything",
            description = "mode=MERGE only adds grants; mode=REPLACE makes each role in the file match it exactly.")
    public ResponseEntity<ApiResponse<RoleSyncPreviewResponse>> preview(@RequestParam("file") MultipartFile file,
            @RequestParam(value = "mode", defaultValue = "MERGE") String mode, Authentication authentication)
            throws IOException {
        RoleSyncBundle bundle = syncService.parse(file.getBytes());
        RoleSyncPreviewResponse preview = syncService.preview(bundle, parseMode(mode), authentication.getName(),
                roleCodes(authentication));
        return ResponseEntity.ok(ApiResponse.success(preview));
    }

    @PostMapping("/apply/{token}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:CREATE')")
    @Operation(summary = "Apply a previewed import",
            description = "The token comes from /preview, expires after 15 minutes and works once.")
    public ResponseEntity<ApiResponse<RoleSyncApplyResponse>> apply(@PathVariable String token,
            Authentication authentication) {
        RoleSyncApplyResponse result = syncService.apply(token, authentication.getName());
        return ResponseEntity.ok(ApiResponse.success("Roles and permissions imported", result));
    }

    private static RolePermissionSyncService.Mode parseMode(String mode) {
        try {
            return RolePermissionSyncService.Mode.valueOf(mode.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ValidationException("mode must be MERGE or REPLACE");
        }
    }

    /** The caller's role codes, from their {@code ROLE_<code>} authorities. */
    private static Set<String> roleCodes(Authentication authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith(ROLE_PREFIX))
                .map(a -> a.substring(ROLE_PREFIX.length()))
                .collect(Collectors.toSet());
    }
}
