package com.jeevantech.payroll.security;

import com.jeevantech.payroll.entity.auth.AuthRole;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collection;
import java.util.Objects;

/**
 * Keeps support accounts and the restricted support role out of the company's reach.
 *
 * <p>The test is always "is the caller a full support account", never a permission: a company admin
 * can grant any permission to any of their own roles, so a permission would protect nothing. To
 * everyone else a support account or the support role does not exist (404).
 */
public final class SupportProtection {

    public static final String RESTRICTED_ROLE = "SUPPORT_RESTRICTED";

    private SupportProtection() {
    }

    public static boolean callerIsFullSupport() {
        UserPrincipal caller = caller();
        return caller != null && caller.isFullSupport();
    }

    public static boolean callerIs(Integer userId) {
        UserPrincipal caller = caller();
        return caller != null && Objects.equals(caller.getUserId(), userId);
    }

    // ── accounts ──

    public static boolean canSee(AuthUser user) {
        return !user.isSupport() || callerIsFullSupport() || callerIs(user.getUserId());
    }

    public static void requireVisible(AuthUser user) {
        if (!canSee(user)) {
            throw new ResourceNotFoundException("User", "id", user.getUserId());
        }
    }

    /**
     * For the company's user screens, which never change a support account: those are changed only
     * from the support account screens, which stop a person removing their own access.
     */
    public static void requireEmployeeAccount(AuthUser user) {
        if (!user.isSupport()) {
            return;
        }
        if (!callerIsFullSupport()) {
            throw new ResourceNotFoundException("User", "id", user.getUserId());
        }
        throw new ValidationException("Support accounts are changed from Support Accounts, not from user management.");
    }

    // ── the support role ──

    public static boolean isSupportRole(AuthRole role) {
        return RESTRICTED_ROLE.equals(role.getRoleCode());
    }

    public static boolean canSee(AuthRole role) {
        return !isSupportRole(role) || callerIsFullSupport();
    }

    public static void requireVisible(AuthRole role) {
        if (!canSee(role)) {
            throw new ResourceNotFoundException("Role", "id", role.getRoleId());
        }
    }

    /** The support role is given only by the support account screens, so no other path may assign it. */
    public static void requireAssignable(Collection<AuthRole> roles) {
        for (AuthRole role : roles) {
            if (isSupportRole(role)) {
                requireVisible(role);
                throw new ValidationException("The " + RESTRICTED_ROLE + " role is only for support accounts.");
            }
        }
    }

    private static UserPrincipal caller() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return authentication != null && authentication.getPrincipal() instanceof UserPrincipal principal
                ? principal : null;
    }
}
