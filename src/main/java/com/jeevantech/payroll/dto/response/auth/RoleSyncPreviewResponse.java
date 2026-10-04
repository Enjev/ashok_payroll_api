package com.jeevantech.payroll.dto.response.auth;

import java.util.List;

/**
 * What an import would do, computed without writing anything. {@code token} confirms it via
 * {@code POST /role-sync/apply/{token}}; it is null when the import is blocked.
 */
public record RoleSyncPreviewResponse(
        String token,
        String mode,
        boolean blocked,
        List<String> errors,
        List<String> warnings,
        String sourceEnv,
        String sourceSchemaVersion,
        String targetSchemaVersion,
        Summary summary,
        List<RolePlan> roles) {

    public record Summary(
            int rolesToCreate,
            int rolesToUpdate,
            int rolesUnchanged,
            int rolesSkipped,
            int grantsAdded,
            int grantsRemoved) {
    }

    /** {@code status} is CREATE, UPDATE, UNCHANGED or SKIPPED. */
    public record RolePlan(
            String code,
            String status,
            List<String> added,
            List<String> removed,
            List<String> autoAddedViews,
            List<String> unknownGrants,
            List<String> metadataChanges,
            List<String> warnings) {
    }
}
