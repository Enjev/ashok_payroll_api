package com.jeevantech.payroll.dto.response.auth;

import java.util.List;

/** What an import actually changed. */
public record RoleSyncApplyResponse(
        int rolesCreated,
        int rolesUpdated,
        int grantsAdded,
        int grantsRemoved,
        List<String> skippedRoles) {
}
