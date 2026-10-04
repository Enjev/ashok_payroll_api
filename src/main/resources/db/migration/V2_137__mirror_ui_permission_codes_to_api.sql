-- V2_137 - Align API permission checks with the codes the UI already uses (O-11 / A30).
--
-- The API now ALSO accepts the UI's codes (LEAVE_BALANCE:*, SALARY_AUDIT:VIEW_ALL,
-- SALARY_INCREMENT:CREATE, EXIT_PROCESS:*, IT_DECLARATION:APPROVE for reject, PAYROLL_SETTINGS:*
-- for Benefits Norms). All of these codes were already seeded by V2_114 / V2_120, so no new
-- entity or operation is introduced here. This migration only makes sure every role that held the
-- "nearest" legacy code also holds the UI code, so the role matrix and the UI stay consistent
-- and nobody loses access.
--
--   legacy code (what the API used to require)      ->  UI code
--   LEAVE:VIEW_ALL                                  ->  LEAVE_BALANCE:VIEW_ALL
--   LEAVE:VIEW_OWN                                  ->  LEAVE_BALANCE:VIEW_OWN
--   SALARY_ASSIGNMENT:VIEW_ALL                      ->  SALARY_AUDIT:VIEW_ALL
--   SALARY_ASSIGNMENT:CREATE                        ->  SALARY_INCREMENT:CREATE
--   SALARY_ASSIGNMENT:APPROVE                       ->  IT_DECLARATION:APPROVE
--   EMPLOYEE:VIEW_ALL                               ->  EXIT_PROCESS:VIEW_ALL
--   EMPLOYEE:VIEW_OWN                               ->  EXIT_PROCESS:VIEW_OWN
--   EMPLOYEE:UPDATE_OWN                             ->  EXIT_PROCESS:APPLY
--
-- Idempotent: pairs are created only when missing; grants use ON CONFLICT DO NOTHING.

SELECT setval(pg_get_serial_sequence('auth_entity_operation', 'entity_operation_id'),
    GREATEST(COALESCE((SELECT MAX(entity_operation_id) FROM auth_entity_operation), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_role_entity_operation', 'reo_id'),
    GREATEST(COALESCE((SELECT MAX(reo_id) FROM auth_role_entity_operation), 0), 1), true);

-- Make sure the target entity/operation pairs exist (they do since V2_114; this is a safety net).
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP, 'SYSTEM'
FROM (VALUES
    ('LEAVE_BALANCE', 'VIEW_ALL'), ('LEAVE_BALANCE', 'VIEW_OWN'),
    ('SALARY_AUDIT', 'VIEW_ALL'), ('SALARY_INCREMENT', 'CREATE'),
    ('IT_DECLARATION', 'APPROVE'),
    ('EXIT_PROCESS', 'VIEW_ALL'), ('EXIT_PROCESS', 'VIEW_OWN'), ('EXIT_PROCESS', 'APPLY')
) AS p(entity_code, op_name)
JOIN auth_entity e ON e.entity_code = p.entity_code
JOIN LATERAL (
    SELECT ao.auth_operation_id FROM auth_operation ao
    WHERE ao.auth_operation_name = p.op_name ORDER BY ao.auth_operation_id LIMIT 1
) o ON true
WHERE NOT EXISTS (
    SELECT 1 FROM auth_entity_operation eo
    WHERE eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id
);

-- Mirror grants: every role holding the legacy code also gets the UI code.
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT DISTINCT reo.role_id, neo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM (VALUES
    ('LEAVE', 'VIEW_ALL', 'LEAVE_BALANCE', 'VIEW_ALL'),
    ('LEAVE', 'VIEW_OWN', 'LEAVE_BALANCE', 'VIEW_OWN'),
    ('SALARY_ASSIGNMENT', 'VIEW_ALL', 'SALARY_AUDIT', 'VIEW_ALL'),
    ('SALARY_ASSIGNMENT', 'CREATE', 'SALARY_INCREMENT', 'CREATE'),
    ('SALARY_ASSIGNMENT', 'APPROVE', 'IT_DECLARATION', 'APPROVE'),
    ('EMPLOYEE', 'VIEW_ALL', 'EXIT_PROCESS', 'VIEW_ALL'),
    ('EMPLOYEE', 'VIEW_OWN', 'EXIT_PROCESS', 'VIEW_OWN'),
    ('EMPLOYEE', 'UPDATE_OWN', 'EXIT_PROCESS', 'APPLY')
) AS m(old_entity, old_op, new_entity, new_op)
JOIN auth_entity oe ON oe.entity_code = m.old_entity
JOIN auth_operation oo ON oo.auth_operation_name = m.old_op
JOIN auth_entity_operation oeo ON oeo.entity_id = oe.entity_id AND oeo.auth_operation_id = oo.auth_operation_id
JOIN auth_role_entity_operation reo ON reo.entity_operation_id = oeo.entity_operation_id
JOIN auth_entity ne ON ne.entity_code = m.new_entity
JOIN auth_operation no_ ON no_.auth_operation_name = m.new_op
JOIN auth_entity_operation neo ON neo.entity_id = ne.entity_id AND neo.auth_operation_id = no_.auth_operation_id
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;
