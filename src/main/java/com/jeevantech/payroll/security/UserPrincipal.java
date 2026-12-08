package com.jeevantech.payroll.security;

import com.jeevantech.payroll.entity.auth.AuthRole;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.auth.UserType;
import lombok.Data;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.HashSet;
import java.util.Set;

@Data
public class UserPrincipal implements UserDetails {

    private Integer userId;
    private String username;
    private String password;
    private String empNo;
    private boolean isActive;
    private boolean canLogin;
    private Integer sessionVersion;
    private Collection<? extends GrantedAuthority> authorities;
    private UserType userType = UserType.EMPLOYEE;
    private boolean fullSupport;
    private String supportSignature;

    public UserPrincipal(Integer userId, String username, String password, String empNo, boolean isActive,
            boolean canLogin, Integer sessionVersion, Collection<? extends GrantedAuthority> authorities) {
        this.userId = userId;
        this.username = username;
        this.password = password;
        this.empNo = empNo;
        this.isActive = isActive;
        this.canLogin = canLogin;
        this.sessionVersion = sessionVersion;
        this.authorities = authorities;
    }

    /** A principal from authority names already resolved, e.g. by AuthUserRepository.findAuthorityNames. */
    public static UserPrincipal create(AuthUser user, java.util.Collection<String> authorityNames) {
        Set<GrantedAuthority> authorities = new HashSet<>();
        for (String name : authorityNames) {
            if (name != null && !name.isBlank()) authorities.add(new SimpleGrantedAuthority(name));
        }
        return of(user, authorities);
    }

    public static UserPrincipal create(AuthUser user) {
        Set<GrantedAuthority> authorities = new HashSet<>();

        // Add role-based authorities
        for (AuthRole role : user.getRoles()) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + role.getRoleCode()));

            // Add NEW RBAC permission-based authorities from auth_role_entity_operation
            // Format: ENTITY:OPERATION (e.g., LEAVE:APPLY, EMPLOYEE:VIEW_ALL)
            role.getRoleEntityOperations().forEach(roleEntityOp -> {
                String entityCode = roleEntityOp.getEntityOperation().getEntity().getEntityCode();
                String operationName = roleEntityOp.getEntityOperation().getOperation().getOperationName();
                String permission = entityCode + ":" + operationName;
                authorities.add(new SimpleGrantedAuthority(permission));
            });

            // Add LEGACY permissions from auth_role_permission table (retired — kept for
            // backward compatibility; the table is empty now that all grants use the
            // ENTITY:OPERATION scheme built above).
            role.getPermissions().forEach(permission -> {
                authorities.add(new SimpleGrantedAuthority(permission.getPermCode()));
            });
        }

        return of(user, authorities);
    }

    private static UserPrincipal of(AuthUser user, Set<GrantedAuthority> authorities) {
        UserPrincipal principal = new UserPrincipal(
                user.getUserId(),
                user.getUsername(),
                user.getPasswordHash(),
                user.getEmpNo(),
                user.getIsActive(),
                user.getCanLogin() != null ? user.getCanLogin() : false,
                user.getSessionVersion() != null ? user.getSessionVersion() : 1,
                authorities);
        principal.setUserType(user.getUserType());
        principal.setFullSupport(user.isFullSupport());
        principal.setSupportSignature(user.supportSignature());
        return principal;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return authorities;
    }

    @Override
    public String getPassword() {
        return password;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return isActive && canLogin;
    }
}
