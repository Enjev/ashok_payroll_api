package com.jeevantech.payroll.dto.request.auth;

import java.util.List;

/**
 * The file that moves roles and their grants between environments (format
 * {@code payroll-role-permissions}, version 1).
 *
 * <p>Everything is keyed by code, never by id: ids differ per environment. A grant is an
 * {@code ENTITY:OPERATION} string. Users and user-to-role assignments are deliberately not part of it.
 */
public record RoleSyncBundle(
        String format,
        Integer version,
        String exportedAt,
        String exportedBy,
        Source source,
        String checksum,
        List<RoleEntry> roles) {

    public static final String FORMAT = "payroll-role-permissions";
    public static final int CURRENT_VERSION = 1;

    /** Where the file came from: the Spring profile and the latest applied Flyway version. */
    public record Source(String env, String schemaVersion) {
    }

    /** One role with every grant it holds, sorted and de-duplicated. */
    public record RoleEntry(
            String code,
            String displayName,
            String description,
            String type,
            Boolean isActive,
            List<String> grants) {
    }
}
