package com.jeevantech.payroll.security;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

@Component("ownershipGuard")
public class OwnershipGuard {
    public boolean isSelf(Authentication authentication, String empNo) {
        if (authentication == null || authentication.getPrincipal() == null) {
            return false;
        }
        if (authentication.getPrincipal() instanceof UserPrincipal) {
            UserPrincipal user = (UserPrincipal) authentication.getPrincipal();
            return empNo != null && empNo.equals(user.getEmpNo());
        }
        return false;
    }
}
