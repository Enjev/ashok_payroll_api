package com.jeevantech.payroll.service.auth;

import com.jeevantech.payroll.security.CachedUserPrincipalLoader;
import com.jeevantech.payroll.dto.request.auth.PermissionRequest;
import com.jeevantech.payroll.dto.response.auth.PermissionResponse;
import com.jeevantech.payroll.entity.auth.AuthPermission;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.auth.AuthPermissionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthPermissionService {

    private final CachedUserPrincipalLoader principalLoader;
    private final AuthPermissionRepository permissionRepository;

    @Transactional
    public PermissionResponse createOrUpdatePermission(PermissionRequest request) {
        AuthPermission permission;

        if (request.getPermId() != null) {
            permission = permissionRepository.findById(request.getPermId())
                    .orElseThrow(() -> new ResourceNotFoundException("Permission", "id", request.getPermId()));
            log.info("Updating permission: {}", request.getPermId());
        } else {
            if (permissionRepository.findByPermCode(request.getPermCode()).isPresent()) {
                throw new DuplicateResourceException("Permission", "code", request.getPermCode());
            }
            permission = new AuthPermission();
            log.info("Creating new permission");
        }

        permission.setPermCode(request.getPermCode());
        permission.setPermGroup(request.getPermGroup());
        permission.setDescription(request.getDescription());

        permission = permissionRepository.save(permission);
        principalLoader.evictAll();
        return mapToPermissionResponse(permission);
    }

    @Transactional(readOnly = true)
    public List<PermissionResponse> getAllPermissions(String permGroup) {
        List<AuthPermission> permissions;
        if (permGroup != null && !permGroup.isEmpty()) {
            permissions = permissionRepository.findByPermGroup(permGroup);
        } else {
            permissions = permissionRepository.findAll();
        }
        return permissions.stream()
                .map(this::mapToPermissionResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public PermissionResponse getPermissionById(Integer permId) {
        AuthPermission permission = permissionRepository.findById(permId)
                .orElseThrow(() -> new ResourceNotFoundException("Permission", "id", permId));
        return mapToPermissionResponse(permission);
    }

    @Transactional
    public void deletePermission(Integer permId) {
        if (!permissionRepository.existsById(permId)) {
            throw new ResourceNotFoundException("Permission", "id", permId);
        }
        permissionRepository.deleteById(permId);
        principalLoader.evictAll();
        log.info("Permission deleted: {}", permId);
    }

    private PermissionResponse mapToPermissionResponse(AuthPermission permission) {
        return PermissionResponse.builder()
                .permId(permission.getPermId())
                .permCode(permission.getPermCode())
                .permGroup(permission.getPermGroup())
                .description(permission.getDescription())
                .build();
    }
}
