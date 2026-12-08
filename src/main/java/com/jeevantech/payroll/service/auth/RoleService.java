package com.jeevantech.payroll.service.auth;

import com.jeevantech.payroll.security.CachedUserPrincipalLoader;
import com.jeevantech.payroll.security.SupportProtection;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.dto.request.auth.AssignPermissionRequest;
import com.jeevantech.payroll.dto.request.auth.RoleRequest;
import com.jeevantech.payroll.dto.request.auth.UpdateRolePermissionRequest;
import com.jeevantech.payroll.dto.response.auth.PermissionResponse;
import com.jeevantech.payroll.dto.response.auth.RoleResponse;
import com.jeevantech.payroll.entity.auth.AuthEntityOperation;
import com.jeevantech.payroll.entity.auth.AuthPermission;
import com.jeevantech.payroll.entity.auth.AuthRole;
import com.jeevantech.payroll.entity.auth.AuthRoleEntityOperation;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.auth.AuthPermissionRepository;
import com.jeevantech.payroll.repository.auth.AuthRoleEntityOperationRepository;
import com.jeevantech.payroll.repository.auth.AuthRoleRepository;
import com.jeevantech.payroll.repository.auth.EntityOperationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RoleService {

    private final CachedUserPrincipalLoader principalLoader;
    private final AuthRoleRepository roleRepository;
    private final AuthPermissionRepository permissionRepository;
    private final EntityOperationRepository entityOperationRepository;
    private final AuthRoleEntityOperationRepository roleEntityOperationRepository;

    // ===== Role Management =====

    @Transactional
    public RoleResponse createOrUpdateRole(RoleRequest request) {
        AuthRole role;

        if (request.getRoleId() != null) {
            role = roleRepository.findById(request.getRoleId())
                    .orElseThrow(() -> new ResourceNotFoundException("Role", "id", request.getRoleId()));
            SupportProtection.requireVisible(role);
            if (SupportProtection.isSupportRole(role)
                    && !SupportProtection.RESTRICTED_ROLE.equals(request.getRoleCode())) {
                throw new ValidationException("The " + SupportProtection.RESTRICTED_ROLE + " role cannot be renamed.");
            }
            log.info("Updating role: {}", request.getRoleId());
        } else {
            if (roleRepository.findByRoleCode(request.getRoleCode()).isPresent()) {
                throw new DuplicateResourceException("Role", "code", request.getRoleCode());
            }
            role = new AuthRole();
            role.setPermissions(new HashSet<>());
            log.info("Creating new role");
        }

        role.setRoleCode(request.getRoleCode());
        role.setRoleDisplayName(request.getRoleDisplayName());
        role.setRoleDescription(request.getRoleDescription());
        role.setIsActive(request.getIsActive() != null ? request.getIsActive() : true);
        role.setRoleType(request.getRoleType());

        if (request.getPermissionIds() != null) {
            Set<AuthPermission> permissions = new HashSet<>(
                    permissionRepository.findAllById(request.getPermissionIds()));
            role.setPermissions(permissions);
        }

        role = roleRepository.save(role);
        principalLoader.evictAll(); // role active flag / permission set changed
        return mapToRoleResponse(role);
    }

    @Transactional(readOnly = true)
    public List<RoleResponse> getAllRoles() {
        return roleRepository.findAll().stream()
                .filter(SupportProtection::canSee)
                .map(this::mapToRoleResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Page<RoleResponse> searchRoles(String searchTerm, Pageable pageable) {
        String normalizedSearchTerm = (searchTerm != null && !searchTerm.trim().isEmpty())
                ? searchTerm.trim()
                : null;

        log.info("Searching roles with term: {}", normalizedSearchTerm);

        Page<AuthRole> roles = roleRepository.searchRoles(normalizedSearchTerm,
                SupportProtection.callerIsFullSupport(), pageable);
        return roles.map(this::mapToRoleResponse);
    }

    @Transactional(readOnly = true)
    public RoleResponse getRoleById(Integer roleId) {
        AuthRole role = roleRepository.findByIdWithPermissions(roleId)
                .orElseThrow(() -> new ResourceNotFoundException("Role", "id", roleId));
        SupportProtection.requireVisible(role);
        return mapToRoleResponse(role);
    }

    @Transactional
    public void deleteRole(Integer roleId) {
        AuthRole role = roleRepository.findById(roleId)
                .orElseThrow(() -> new ResourceNotFoundException("Role", "id", roleId));
        SupportProtection.requireVisible(role);
        if (SupportProtection.isSupportRole(role)) {
            throw new ValidationException("The " + SupportProtection.RESTRICTED_ROLE + " role cannot be deleted.");
        }
        roleRepository.deleteById(roleId);
        principalLoader.evictAll();
        log.info("Role deleted: {}", roleId);
    }

    // ===== Role Permission Management =====

    @Transactional
    public void assignPermissionsToRole(Integer roleId, AssignPermissionRequest request) {
        log.info("Assigning permissions to role: {}", roleId);

        AuthRole role = roleRepository.findById(roleId)
                .orElseThrow(() -> new ResourceNotFoundException("Role", "id", roleId));
        SupportProtection.requireVisible(role);

        Set<AuthPermission> permissions = new HashSet<>(
                permissionRepository.findAllById(request.getPermissionIds()));
        role.setPermissions(permissions);

        roleRepository.save(role);
        principalLoader.evictAll();
        log.info("Permissions assigned successfully to role: {}", roleId);
    }

    @Transactional(readOnly = true)
    public List<PermissionResponse> getPermissionsForRole(Integer roleId) {
        AuthRole role = roleRepository.findByIdWithPermissions(roleId)
                .orElseThrow(() -> new ResourceNotFoundException("Role", "id", roleId));
        SupportProtection.requireVisible(role);
        return role.getPermissions().stream()
                .map(this::mapToPermissionResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public void updateRolePermission(Integer roleId, Integer permId, boolean grant) {
        AuthRole role = roleRepository.findByIdWithPermissions(roleId)
                .orElseThrow(() -> new ResourceNotFoundException("Role", "id", roleId));
        SupportProtection.requireVisible(role);

        AuthPermission permission = permissionRepository.findById(permId)
                .orElseThrow(() -> new ResourceNotFoundException("Permission", "id", permId));

        if (grant) {
            role.getPermissions().add(permission);
        } else {
            role.getPermissions().remove(permission);
        }

        roleRepository.save(role);
        principalLoader.evictAll();
        log.info("Updated permission {} for role {} with grant={}", permId, roleId, grant);
    }

    // ===== Role Permission Matrix (Legacy UI support) =====

    @Transactional(readOnly = true)
    public Page<Map<String, Object>> getRolePermissions(String searchTerm, int page, int size) {
        List<AuthEntityOperation> allEntityOperations = entityOperationRepository.findAll();

        if (searchTerm != null && !searchTerm.isEmpty()) {
            String term = searchTerm.toLowerCase();
            allEntityOperations = allEntityOperations.stream()
                    .filter(eo -> (eo.getEntity().getEntityName() != null
                            && eo.getEntity().getEntityName().toLowerCase().contains(term)) ||
                            (eo.getEntity().getEntityCode() != null
                                    && eo.getEntity().getEntityCode().toLowerCase().contains(term))
                            ||
                            (eo.getOperation().getOperationName() != null
                                    && eo.getOperation().getOperationName().toLowerCase().contains(term)))
                    .collect(Collectors.toList());
        }

        int total = allEntityOperations.size();
        int fromIndex = Math.min(page * size, total);
        int toIndex = Math.min(fromIndex + size, total);
        List<AuthEntityOperation> pagedEntityOperations = allEntityOperations.subList(fromIndex, toIndex);

        List<AuthRole> roles = roleRepository.findAll().stream()
                .filter(SupportProtection::canSee)
                .collect(Collectors.toList());

        List<Map<String, Object>> rows = pagedEntityOperations.stream()
                .map(entityOperation -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", entityOperation.getEntityOperationId());
                    row.put("entity", entityOperation.getEntity().getEntityName());
                    row.put("operation", entityOperation.getOperation().getOperationName());

                    for (AuthRole role : roles) {
                        boolean hasPermission = roleEntityOperationRepository
                                .existsByRole_RoleIdAndEntityOperation_EntityOperationId(role.getRoleId(),
                                        entityOperation.getEntityOperationId());
                        row.put(role.getRoleCode(), hasPermission ? 1 : 0);
                    }
                    return row;
                })
                .collect(Collectors.toList());

        return new PageImpl<>(rows, PageRequest.of(page, size), total);
    }

    @Transactional
    public void updateRolePermission(UpdateRolePermissionRequest request) {
        AuthRole role = roleRepository.findById(request.getRoleId())
                .orElseThrow(() -> new ResourceNotFoundException("Role", "id", request.getRoleId()));
        SupportProtection.requireVisible(role);

        AuthEntityOperation entityOperation = entityOperationRepository.findById(request.getEntityOperationId())
                .orElseThrow(
                        () -> new ResourceNotFoundException("EntityOperation", "id", request.getEntityOperationId()));

        String entityCode = entityOperation.getEntity().getEntityCode();
        String operation = entityOperation.getOperation().getOperationName();

        if (request.getValue() != null && request.getValue() == 1) {
            grant(role, entityOperation);
            ensureViewFor(role, entityCode, operation);
        } else {
            revoke(role, entityOperation);
            dropActionsWhenViewGone(role, entityCode, operation);
        }
        principalLoader.evictAll(); // matrix edit: every holder of this role changes
    }

    private void grant(AuthRole role, AuthEntityOperation entityOperation) {
        if (!roleEntityOperationRepository.existsByRole_RoleIdAndEntityOperation_EntityOperationId(
                role.getRoleId(), entityOperation.getEntityOperationId())) {
            roleEntityOperationRepository.save(AuthRoleEntityOperation.builder()
                    .role(role)
                    .entityOperation(entityOperation)
                    .build());
            log.info("Granted entity-operation {} to role {}", entityOperation.getEntityOperationId(),
                    role.getRoleId());
        }
    }

    private void revoke(AuthRole role, AuthEntityOperation entityOperation) {
        roleEntityOperationRepository.findByRole_RoleIdAndEntityOperation_EntityOperationId(
                role.getRoleId(), entityOperation.getEntityOperationId()).ifPresent(mapping -> {
                    roleEntityOperationRepository.delete(mapping);
                    log.info("Revoked entity-operation {} from role {}", entityOperation.getEntityOperationId(),
                            role.getRoleId());
                });
    }

    /**
     * A page opens only with its view, so granting an action also grants the entity's view (narrow
     * VIEW_OWN for self-service operations). Approval inboxes are keyed on the employee view.
     */
    private void ensureViewFor(AuthRole role, String entityCode, String operation) {
        if (!PermissionRules.requiresView(operation)) {
            return;
        }
        Set<String> held = roleEntityOperationRepository.findByRole_RoleId(role.getRoleId()).stream()
                .map(m -> m.getEntityOperation().getEntity().getEntityCode() + ":"
                        + m.getEntityOperation().getOperation().getOperationName())
                .collect(Collectors.toSet());
        List<AuthEntityOperation> catalogue = entityOperationRepository.findAll();
        Set<String> catalogueCodes = catalogue.stream()
                .filter(eo -> Boolean.TRUE.equals(eo.getIsActive()))
                .map(eo -> eo.getEntity().getEntityCode() + ":" + eo.getOperation().getOperationName())
                .collect(Collectors.toSet());

        PermissionRules.requiredViewFor(entityCode, operation, held, catalogueCodes).ifPresent(view -> {
            int split = view.indexOf(':');
            findPair(catalogue, view.substring(0, split), view.substring(split + 1)).ifPresent(eo -> {
                grant(role, eo);
                log.info("Granted {} to role {} because {}:{} requires a view", view, role.getRoleId(),
                        entityCode, operation);
            });
        });
    }

    /** Revoking the last view of an entity also revokes that entity's actions, which could no longer be reached. */
    private void dropActionsWhenViewGone(AuthRole role, String entityCode, String operation) {
        if (!PermissionRules.isViewOp(operation)) {
            return;
        }
        List<AuthRoleEntityOperation> held = roleEntityOperationRepository.findByRole_RoleId(role.getRoleId());
        boolean stillHasView = held.stream().anyMatch(m ->
                entityCode.equals(m.getEntityOperation().getEntity().getEntityCode())
                        && PermissionRules.isViewOp(m.getEntityOperation().getOperation().getOperationName()));
        if (stillHasView) {
            return;
        }
        for (AuthRoleEntityOperation mapping : held) {
            String heldEntity = mapping.getEntityOperation().getEntity().getEntityCode();
            String heldOp = mapping.getEntityOperation().getOperation().getOperationName();
            if (entityCode.equals(heldEntity) && PermissionRules.requiresView(heldOp)
                    && !PermissionRules.isInboxApproval(heldEntity, heldOp)) {
                roleEntityOperationRepository.delete(mapping);
                log.info("Revoked {}:{} from role {} because its last view was removed", heldEntity, heldOp,
                        role.getRoleId());
            }
        }
    }

    private Optional<AuthEntityOperation> findPair(List<AuthEntityOperation> catalogue, String entityCode,
            String operation) {
        return catalogue.stream()
                .filter(eo -> Boolean.TRUE.equals(eo.getIsActive())
                        && entityCode.equals(eo.getEntity().getEntityCode())
                        && operation.equals(eo.getOperation().getOperationName()))
                .findFirst();
    }

    // ===== Mapping Methods =====

    private RoleResponse mapToRoleResponse(AuthRole role) {
        List<PermissionResponse> permissions = role.getPermissions().stream()
                .map(this::mapToPermissionResponse)
                .collect(Collectors.toList());

        return RoleResponse.builder()
                .roleId(role.getRoleId())
                .roleCode(role.getRoleCode())
                .roleDisplayName(role.getRoleDisplayName())
                .roleDescription(role.getRoleDescription())
                .isActive(role.getIsActive())
                .roleType(role.getRoleType())
                .permissions(permissions)
                .build();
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
