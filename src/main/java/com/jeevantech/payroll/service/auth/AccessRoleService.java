package com.jeevantech.payroll.service.auth;

import com.jeevantech.payroll.security.CachedUserPrincipalLoader;
import com.jeevantech.payroll.security.SupportProtection;
import com.jeevantech.payroll.dto.request.auth.AccessRoleRequest;
import com.jeevantech.payroll.dto.response.auth.AccessRoleResponse;
import com.jeevantech.payroll.entity.auth.AuthAccessRole;
import com.jeevantech.payroll.entity.auth.AuthRole;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.auth.AuthAccessRoleRepository;
import com.jeevantech.payroll.repository.auth.AuthRoleRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccessRoleService {

    private final CachedUserPrincipalLoader principalLoader;
    private final AuthAccessRoleRepository accessRoleRepository;
    private final AuthRoleRepository roleRepository;

    @Transactional
    public AccessRoleResponse createOrUpdateAccessRole(AccessRoleRequest request) {
        AuthAccessRole accessRole;

        AuthRole role = roleRepository.findById(request.getRoleId())
                .orElseThrow(() -> new ResourceNotFoundException("Role", "id", request.getRoleId()));
        SupportProtection.requireAssignable(List.of(role));

        if (request.getAccessRoleId() != null) {
            accessRole = accessRoleRepository.findById(request.getAccessRoleId())
                    .orElseThrow(() -> new ResourceNotFoundException("AccessRole", "id", request.getAccessRoleId()));
            log.info("Updating access role: {}", request.getAccessRoleId());
        } else {
            if (accessRoleRepository.findByAccessRoleName(request.getAccessRoleName()).isPresent()) {
                throw new DuplicateResourceException("AccessRole", "name", request.getAccessRoleName());
            }
            accessRole = new AuthAccessRole();
            log.info("Creating new access role");
        }

        accessRole.setAccessRoleName(request.getAccessRoleName());
        accessRole.setRole(role);
        accessRole.setIsActive(request.getIsActive() != null ? request.getIsActive() : true);

        accessRole = accessRoleRepository.save(accessRole);
        principalLoader.evictAll();
        return mapToAccessRoleResponse(accessRole);
    }

    @Transactional(readOnly = true)
    public Page<AccessRoleResponse> getAllAccessRoles(String searchTerm, int page, int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<AuthAccessRole> accessRoles;

        if (searchTerm != null && !searchTerm.trim().isEmpty()) {
            accessRoles = accessRoleRepository.findAllWithSearch(searchTerm.trim(), pageable);
        } else {
            accessRoles = accessRoleRepository.findAll(pageable);
        }

        return accessRoles.map(this::mapToAccessRoleResponse);
    }

    @Transactional(readOnly = true)
    public List<AccessRoleResponse> getAllAccessRolesList() {
        return accessRoleRepository.findAllWithRole().stream()
                .map(this::mapToAccessRoleResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public AccessRoleResponse getAccessRoleById(Integer accessId) {
        AuthAccessRole accessRole = accessRoleRepository.findByIdWithRole(accessId)
                .orElseThrow(() -> new ResourceNotFoundException("AccessRole", "id", accessId));
        return mapToAccessRoleResponse(accessRole);
    }

    @Transactional
    public void deleteAccessRole(Integer accessId) {
        if (!accessRoleRepository.existsById(accessId)) {
            throw new ResourceNotFoundException("AccessRole", "id", accessId);
        }
        accessRoleRepository.deleteById(accessId);
        principalLoader.evictAll();
        log.info("Access role deleted: {}", accessId);
    }

    private AccessRoleResponse mapToAccessRoleResponse(AuthAccessRole accessRole) {
        return AccessRoleResponse.builder()
                .accessId(accessRole.getAccessId())
                .accessRoleId(accessRole.getAccessId())
                .accessRoleName(accessRole.getAccessRoleName())
                .roleId(accessRole.getRole().getRoleId())
                .roleName(accessRole.getRole().getRoleDescription() != null
                        ? accessRole.getRole().getRoleDescription()
                        : accessRole.getRole().getRoleCode())
                .roleCode(accessRole.getRole().getRoleCode())
                .isActive(accessRole.getIsActive())
                .status(accessRole.getIsActive() ? 1 : 0)
                .build();
    }
}
