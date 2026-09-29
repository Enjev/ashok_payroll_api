-- V2_117 — Dedicated WORK_MANAGEMENT section permission (entry gate).
--
-- Problem: entering the Work Management section (SideNav item + routes
-- /attendance/work-management and /work-management, page title "Work
-- Management") required MACHINE_ASSIGNMENT:VIEW_ALL — a data-entity permission.
-- Admins had to grant a whole entity just to show a menu item, and the
-- MACHINE_ASSIGNMENT pairs are really only needed for the mutating controls
-- inside the page (assign / performance / delete).
--
-- Change: the section is now gated by WORK_MANAGEMENT:VIEW_ALL /
-- WORK_MANAGEMENT:VIEW_OWN only; MACHINE_ASSIGNMENT operations keep meaning
-- "may edit on the page". Backend read endpoints of the page accept the
-- WORK_MANAGEMENT view pairs in the same release.
--
-- Grants (idempotent):
--   * SUPER_ADMIN and HR_ADMIN get both view pairs.
--   * Every role that could previously enter the section (holds
--     MACHINE_ASSIGNMENT:VIEW_ALL — includes SUPERVISOR via V2_116) is mirrored
--     to WORK_MANAGEMENT:VIEW_ALL so nobody loses access.

-- STEP 0: resync serial sequences (defensive; mirrors V2_114 STEP 0b)
SELECT setval(
    pg_get_serial_sequence('auth_entity', 'entity_id'),
    GREATEST(COALESCE((SELECT MAX(entity_id) FROM auth_entity), 0), 1),
    true);
SELECT setval(
    pg_get_serial_sequence('auth_operation', 'auth_operation_id'),
    GREATEST(COALESCE((SELECT MAX(auth_operation_id) FROM auth_operation), 0), 1),
    true);
SELECT setval(
    pg_get_serial_sequence('auth_entity_operation', 'entity_operation_id'),
    GREATEST(COALESCE((SELECT MAX(entity_operation_id) FROM auth_entity_operation), 0), 1),
    true);
SELECT setval(
    pg_get_serial_sequence('auth_role_entity_operation', 'reo_id'),
    GREATEST(COALESCE((SELECT MAX(reo_id) FROM auth_role_entity_operation), 0), 1),
    true);

-- STEP 1: Entity (entity_code is unique)
INSERT INTO auth_entity (entity_code, entity_name, is_active, created_date_time)
SELECT 'WORK_MANAGEMENT', 'Work Management', true, CURRENT_TIMESTAMP
WHERE NOT EXISTS (
    SELECT 1 FROM auth_entity e WHERE e.entity_code = 'WORK_MANAGEMENT'
);

-- STEP 2: Operations (no unique constraint on name -> WHERE NOT EXISTS)
INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT v.op_name, true
FROM (VALUES ('VIEW_ALL'), ('VIEW_OWN')) v(op_name)
WHERE NOT EXISTS (
    SELECT 1 FROM auth_operation o WHERE o.auth_operation_name = v.op_name
);

-- STEP 3: Entity-Operation pairs
-- (LATERAL pick of lowest operation id guards against duplicate operation names)
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP, 'SYSTEM'
FROM auth_entity e
CROSS JOIN (VALUES ('VIEW_ALL'), ('VIEW_OWN')) v(op_name)
JOIN LATERAL (
    SELECT ao.auth_operation_id
    FROM auth_operation ao
    WHERE ao.auth_operation_name = v.op_name
    ORDER BY ao.auth_operation_id
    LIMIT 1
) o ON true
WHERE e.entity_code = 'WORK_MANAGEMENT'
  AND NOT EXISTS (
      SELECT 1 FROM auth_entity_operation eo
      WHERE eo.entity_id = e.entity_id
        AND eo.auth_operation_id = o.auth_operation_id
  );

-- STEP 4a: SUPER_ADMIN / HR_ADMIN get both view pairs
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role r
JOIN auth_entity e ON e.entity_code = 'WORK_MANAGEMENT'
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id
WHERE r.role_code IN ('SUPER_ADMIN', 'HR_ADMIN')
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- STEP 4b: Mirror previous entry gate — every role holding
-- MACHINE_ASSIGNMENT:VIEW_ALL gets WORK_MANAGEMENT:VIEW_ALL
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT DISTINCT src.role_id, wm.eo_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM (
    SELECT reo.role_id
    FROM auth_role_entity_operation reo
    JOIN auth_entity_operation eo ON eo.entity_operation_id = reo.entity_operation_id
    JOIN auth_entity e ON e.entity_id = eo.entity_id AND e.entity_code = 'MACHINE_ASSIGNMENT'
    JOIN auth_operation o ON o.auth_operation_id = eo.auth_operation_id
                         AND o.auth_operation_name = 'VIEW_ALL'
) src
CROSS JOIN LATERAL (
    SELECT eo2.entity_operation_id AS eo_id
    FROM auth_entity e2
    JOIN auth_entity_operation eo2 ON eo2.entity_id = e2.entity_id
    JOIN auth_operation o2 ON o2.auth_operation_id = eo2.auth_operation_id
                          AND o2.auth_operation_name = 'VIEW_ALL'
    WHERE e2.entity_code = 'WORK_MANAGEMENT'
    ORDER BY eo2.entity_operation_id
    LIMIT 1
) wm
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;
