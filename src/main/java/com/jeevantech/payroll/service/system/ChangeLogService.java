package com.jeevantech.payroll.service.system;

import com.jeevantech.payroll.security.SupportProtection;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Reads the change log written by the database (see V2_174).
 *
 * <p>The company sees what support did, including every support sign-in. What it does not see is the
 * support accounts and the support role themselves, the same as everywhere else.</p>
 */
@Service
@RequiredArgsConstructor
public class ChangeLogService {

    /** Counting stops here, so a wide date range stays quick on a large log. */
    static final int COUNT_LIMIT = 10_000;

    private static final String HIDE_SUPPORT =
            " AND NOT COALESCE(l.table_name IN ('auth_user', 'auth_user_role') AND EXISTS (" +
            "   SELECT 1 FROM auth_user u WHERE u.user_type = 'SUPPORT' AND (" +
            "     CAST(u.user_id AS text) = COALESCE(l.new_values ->> 'user_id', l.old_values ->> 'user_id')" +
            "     OR 'user_id=' || u.user_id = ANY (string_to_array(l.record_key, ',')))), FALSE)" +
            " AND NOT COALESCE(l.table_name IN ('auth_role', 'auth_role_entity_operation', 'auth_role_permission') AND EXISTS (" +
            "   SELECT 1 FROM auth_role r WHERE r.role_code = '" + SupportProtection.RESTRICTED_ROLE + "' AND (" +
            "     CAST(r.role_id AS text) = COALESCE(l.new_values ->> 'role_id', l.old_values ->> 'role_id')" +
            "     OR 'role_id=' || r.role_id = ANY (string_to_array(l.record_key, ',')))), FALSE)";

    /**
     * Machine status updates logged before V2_192 stopped recording them. The log is append-only, so
     * they stay stored and are only left out here.
     */
    private static final String HIDE_STATUS_UPDATES =
            " AND NOT (l.action = 'UPDATE' AND (" +
            "   (l.table_name = 'attendance_devices' AND l.new_values - ARRAY['last_seen_at', 'last_punch_at'," +
            "     'clock_drift_seconds', 'user_count', 'log_count', 'fingerprint_count', 'face_count']" +
            "     = CAST('{}' AS jsonb))" +
            "   OR (l.table_name = 'emp_attend_monthly_summary'" +
            "     AND l.new_values - ARRAY['last_consolidated_at'] = CAST('{}' AS jsonb))))";

    private final NamedParameterJdbcTemplate jdbc;

    public record Filter(LocalDate from, LocalDate to, String username, String userType, String action,
                         String table, String recordKey) {
    }

    public record Entry(Long id, Instant occurredAt, String action, String tableName, String recordKey,
                        String oldValues, String newValues, String username, String userType,
                        String ipAddress, String requestPath) {
    }

    /** @param total matching entries, never above {@link #COUNT_LIMIT} + 1 (which means "more than the limit") */
    public record Page(List<Entry> content, int total) {
    }

    @Transactional(readOnly = true)
    public Page search(Filter filter, int page, int size) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String where = where(filter, params, SupportProtection.callerIsFullSupport());
        Integer total = jdbc.queryForObject("SELECT count(*) FROM (SELECT 1 FROM sys_change_log l" + where
                + " LIMIT " + (COUNT_LIMIT + 1) + ") c", params, Integer.class);

        params.addValue("size", size).addValue("offset", (long) page * size);
        List<Entry> content = jdbc.query(
                "SELECT l.id, l.occurred_at, l.action, l.table_name, l.record_key, CAST(l.old_values AS text),"
                        + " CAST(l.new_values AS text), l.username, l.user_type, l.ip_address, l.request_path"
                        + " FROM sys_change_log l" + where
                        + " ORDER BY l.occurred_at DESC, l.id DESC LIMIT :size OFFSET :offset",
                params,
                (rs, i) -> new Entry(rs.getLong(1), rs.getTimestamp(2).toInstant(), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getString(9),
                        rs.getString(10), rs.getString(11)));
        return new Page(content, total == null ? 0 : total);
    }

    /** The tables whose changes are recorded, for the filter list. */
    @Transactional(readOnly = true)
    public List<String> tables() {
        return jdbc.queryForList("SELECT c.relname FROM pg_trigger g JOIN pg_class c ON c.oid = g.tgrelid"
                + " JOIN pg_namespace n ON n.oid = c.relnamespace"
                + " WHERE g.tgname = 'trg_change_log' AND n.nspname = current_schema() ORDER BY c.relname",
                new MapSqlParameterSource(), String.class);
    }

    static String where(Filter f, MapSqlParameterSource params, boolean fullSupport) {
        StringBuilder sql = new StringBuilder(" WHERE TRUE").append(HIDE_STATUS_UPDATES);
        if (f.from() != null) {
            sql.append(" AND l.occurred_at >= :from");
            params.addValue("from", Timestamp.valueOf(f.from().atStartOfDay()));
        }
        if (f.to() != null) {
            sql.append(" AND l.occurred_at < :to");
            params.addValue("to", Timestamp.valueOf(f.to().plusDays(1).atStartOfDay()));
        }
        if (hasText(f.username())) {
            sql.append(" AND strpos(lower(l.username), lower(:username)) > 0");
            params.addValue("username", f.username().trim());
        }
        if (hasText(f.userType())) {
            sql.append(" AND l.user_type = :userType");
            params.addValue("userType", f.userType());
        }
        if (hasText(f.action())) {
            sql.append(" AND l.action = :action");
            params.addValue("action", f.action());
        }
        if (hasText(f.table())) {
            sql.append(" AND l.table_name = :table");
            params.addValue("table", f.table());
        }
        if (hasText(f.recordKey())) {
            sql.append(" AND strpos(l.record_key, :recordKey) > 0");
            params.addValue("recordKey", f.recordKey().trim());
        }
        if (!fullSupport) {
            sql.append(HIDE_SUPPORT);
        }
        return sql.toString();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
