-- Logins for our support team: accounts that are not employees of the company.
--
--   user_type = EMPLOYEE  linked to emp_master through emp_no, as every account was until now
--   user_type = SUPPORT   no emp_no; carries its own name and email
--
-- Support accounts come in two levels. FULL holds every permission, worked out from the level when
-- the user is loaded, so it never needs a grant when a permission is added. RESTRICTED holds the
-- SUPPORT_RESTRICTED role, which is edited like any other role on the Role Permissions screen.

ALTER TABLE auth_user ALTER COLUMN emp_no DROP NOT NULL;

ALTER TABLE auth_user
    ADD COLUMN user_type     VARCHAR(20)  NOT NULL DEFAULT 'EMPLOYEE',
    ADD COLUMN support_level VARCHAR(20),
    ADD COLUMN full_name     VARCHAR(150),
    ADD COLUMN email         VARCHAR(150);

ALTER TABLE auth_user ADD CONSTRAINT chk_auth_user_type CHECK (
    (user_type = 'EMPLOYEE' AND emp_no IS NOT NULL AND support_level IS NULL)
    OR
    (user_type = 'SUPPORT' AND emp_no IS NULL AND email IS NOT NULL AND full_name IS NOT NULL
     AND support_level IS NOT NULL AND support_level IN ('FULL', 'RESTRICTED'))
);

CREATE UNIQUE INDEX uq_auth_user_support_email ON auth_user (lower(email)) WHERE user_type = 'SUPPORT';

-- ── Permission to unlock a login after too many wrong OTPs ─────────────────────────────────────
-- Until now this needed WEBSITE_SETTINGS:UPDATE, which also allows editing users and roles.

SELECT setval(pg_get_serial_sequence('auth_entity_operation', 'entity_operation_id'),
    GREATEST(COALESCE((SELECT MAX(entity_operation_id) FROM auth_entity_operation), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_role_entity_operation', 'reo_id'),
    GREATEST(COALESCE((SELECT MAX(reo_id) FROM auth_role_entity_operation), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_role', 'role_id'),
    GREATEST(COALESCE((SELECT MAX(role_id) FROM auth_role), 0), 1), true);

INSERT INTO auth_entity (entity_code, entity_name, is_active, created_date_time)
SELECT 'LOGIN_UNLOCK', 'Login Unlock', true, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM auth_entity WHERE entity_code = 'LOGIN_UNLOCK');

INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active)
SELECT e.entity_id, o.auth_operation_id, true
FROM auth_entity e
JOIN LATERAL (SELECT ao.auth_operation_id FROM auth_operation ao
              WHERE ao.auth_operation_name = 'UPDATE'
              ORDER BY ao.auth_operation_id LIMIT 1) o ON true
WHERE e.entity_code = 'LOGIN_UNLOCK'
  AND NOT EXISTS (SELECT 1 FROM auth_entity_operation eo
                  WHERE eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id);

-- ── Restricted support: look, diagnose and unlock; no salary, no data changes, no approvals ────

INSERT INTO auth_role (role_code, role_display_name, role_description, is_active, created_by, created_date_time)
SELECT 'SUPPORT_RESTRICTED', 'Support (restricted)',
       'Our support team: view employees and attendance, diagnostics, cron jobs, unlock logins',
       true, 'SYSTEM', CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM auth_role WHERE role_code = 'SUPPORT_RESTRICTED');

INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role r
JOIN (VALUES ('EMPLOYEE', 'VIEW_ALL'),
             ('EMPLOYEE', 'VIEW_DETAIL'),
             ('ATTENDANCE', 'VIEW_ALL'),
             ('WEBSITE_SETTINGS', 'VIEW_ALL'),
             ('LOGIN_UNLOCK', 'UPDATE')) AS p(entity_code, op_name) ON true
JOIN auth_entity e ON e.entity_code = p.entity_code
JOIN auth_operation o ON o.auth_operation_name = p.op_name
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code = 'SUPPORT_RESTRICTED'
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role r
JOIN auth_entity e ON e.entity_code = 'LOGIN_UNLOCK'
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id
WHERE r.role_code = 'SUPER_ADMIN'
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- ── Change log: say whether the person was an employee or support ──────────────────────────────

ALTER TABLE sys_change_log ADD COLUMN user_type VARCHAR(20);

CREATE OR REPLACE FUNCTION sys_write_change(
    p_action VARCHAR, p_table VARCHAR, p_key TEXT, p_old JSONB, p_new JSONB, p_username VARCHAR DEFAULT NULL)
RETURNS VOID LANGUAGE plpgsql AS $$
DECLARE
    actor TEXT := current_setting('app.actor', true);
    kind  TEXT;
BEGIN
    -- Sign-in events name the account themselves, often before anyone is authenticated.
    IF p_username IS NOT NULL THEN
        SELECT u.user_type INTO kind FROM auth_user u WHERE u.username = p_username;
    ELSE
        kind := NULLIF(current_setting('app.user_type', true), '');
    END IF;

    INSERT INTO sys_change_log (action, table_name, record_key, old_values, new_values,
                                username, user_type, ip_address, request_id, request_path)
    VALUES (p_action, p_table, p_key, p_old, p_new,
            left(COALESCE(p_username,
                          CASE WHEN actor IS NULL THEN 'DB:' || session_user
                               WHEN actor = ''    THEN 'SYSTEM'
                               ELSE actor END), 100),
            kind,
            left(NULLIF(current_setting('app.ip', true), ''), 45),
            left(NULLIF(current_setting('app.request_id', true), ''), 100),
            left(NULLIF(current_setting('app.request_path', true), ''), 500));
END $$;
