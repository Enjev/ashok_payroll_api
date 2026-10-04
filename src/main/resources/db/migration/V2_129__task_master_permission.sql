-- V2_129 â€” Dedicated permission for the Task master (Master Setting > Task).
--
-- The Task master used the shared PAYROLL_SETTINGS permissions. It now has its own entity,
-- TASK_MASTER, with VIEW_ALL / CREATE / UPDATE / DELETE, so access to task types can be granted
-- without opening every other master.
--
-- Grants (idempotent):
--   * SUPER_ADMIN and HR_ADMIN get all four operations.
--   * Every role that holds PAYROLL_SETTINGS:<op> is mirrored to TASK_MASTER:<op>, so nobody
--     who could manage the Task master before loses access.

SELECT setval(pg_get_serial_sequence('auth_entity', 'entity_id'),
    GREATEST(COALESCE((SELECT MAX(entity_id) FROM auth_entity), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_entity_operation', 'entity_operation_id'),
    GREATEST(COALESCE((SELECT MAX(entity_operation_id) FROM auth_entity_operation), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_role_entity_operation', 'reo_id'),
    GREATEST(COALESCE((SELECT MAX(reo_id) FROM auth_role_entity_operation), 0), 1), true);

INSERT INTO auth_entity (entity_code, entity_name, is_active, created_date_time)
SELECT 'TASK_MASTER', 'Task Master', true, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM auth_entity e WHERE e.entity_code = 'TASK_MASTER');

INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT v.op_name, true
FROM (VALUES ('VIEW_ALL'), ('CREATE'), ('UPDATE'), ('DELETE')) v(op_name)
WHERE NOT EXISTS (SELECT 1 FROM auth_operation o WHERE o.auth_operation_name = v.op_name);

INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP, 'SYSTEM'
FROM auth_entity e
CROSS JOIN (VALUES ('VIEW_ALL'), ('CREATE'), ('UPDATE'), ('DELETE')) v(op_name)
JOIN LATERAL (
    SELECT ao.auth_operation_id FROM auth_operation ao
    WHERE ao.auth_operation_name = v.op_name ORDER BY ao.auth_operation_id LIMIT 1
) o ON true
WHERE e.entity_code = 'TASK_MASTER'
  AND NOT EXISTS (
      SELECT 1 FROM auth_entity_operation eo
      WHERE eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id
  );

-- SUPER_ADMIN / HR_ADMIN: everything
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role r
JOIN auth_entity e ON e.entity_code = 'TASK_MASTER'
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id
WHERE r.role_code IN ('SUPER_ADMIN', 'HR_ADMIN')
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- Mirror existing grants: PAYROLL_SETTINGS:<op> -> TASK_MASTER:<op>
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT DISTINCT reo.role_id, neo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role_entity_operation reo
JOIN auth_entity_operation oeo ON oeo.entity_operation_id = reo.entity_operation_id
JOIN auth_entity oe ON oe.entity_id = oeo.entity_id AND oe.entity_code = 'PAYROLL_SETTINGS'
JOIN auth_operation oo ON oo.auth_operation_id = oeo.auth_operation_id
JOIN auth_entity ne ON ne.entity_code = 'TASK_MASTER'
JOIN auth_entity_operation neo ON neo.entity_id = ne.entity_id
JOIN auth_operation no_ ON no_.auth_operation_id = neo.auth_operation_id
                       AND no_.auth_operation_name = oo.auth_operation_name
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;
