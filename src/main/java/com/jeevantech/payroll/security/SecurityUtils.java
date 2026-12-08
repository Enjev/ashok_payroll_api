package com.jeevantech.payroll.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static Optional<String> currentEmpNo() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getPrincipal() == null) {
            return Optional.empty();
        }
        if (auth.getPrincipal() instanceof UserPrincipal principal) {
            return Optional.ofNullable(principal.getEmpNo());
        }
        return Optional.empty();
    }

    /** "<name> (Support)" when a support account is signed in, otherwise null. */
    public static String currentSupportSignature() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof UserPrincipal principal
                ? principal.getSupportSignature() : null;
    }

    /** For actor columns that hold text: the employee number, or the login name of a support account. */
    public static Optional<String> currentActorId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UserPrincipal principal
                && principal.getSupportSignature() != null) {
            return Optional.of(principal.getUsername());
        }
        return currentEmpNo();
    }
}
