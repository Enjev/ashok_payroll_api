-- =========================================================================================
-- ADD SHIFT MODULE PERMISSIONS
-- Migration: V1_057__add_shift_permissions.sql
-- =========================================================================================

-- Step 1: Add SHIFT Entity
INSERT INTO auth_entity (entity_code, entity_name, is_active)
VALUES 
    ('SHIFT', 'Shift Management', true)
ON CONFLICT (entity_code) DO NOTHING;

-- Step 2: Ensure Operations exist (CREATE, UPDATE, DELETE, VIEW_ALL, ASSIGN)
INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT 'CREATE', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'CREATE')
UNION ALL
SELECT 'UPDATE', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'UPDATE')
UNION ALL
SELECT 'DELETE', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'DELETE')
UNION ALL
SELECT 'VIEW_ALL', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'VIEW_ALL')
UNION ALL
SELECT 'ASSIGN', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'ASSIGN');

-- Step 3: Create Entity-Operation Mappings
-- Map SHIFT to CREATE, UPDATE, DELETE, VIEW_ALL, ASSIGN
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT 
    e.entity_id,
    o.auth_operation_id,
    true,
    CURRENT_TIMESTAMP,
    'SYSTEM'
FROM auth_entity e
CROSS JOIN auth_operation o
WHERE e.entity_code = 'SHIFT'
  AND o.auth_operation_name IN ('CREATE', 'UPDATE', 'DELETE', 'VIEW_ALL', 'ASSIGN')
  AND NOT EXISTS (
      SELECT 1 FROM auth_entity_operation aeo 
      WHERE aeo.entity_id = e.entity_id AND aeo.auth_operation_id = o.auth_operation_id
  );

-- Step 4: Assign Permissions to Roles
-- Grant ALL Shift permissions to SUPER_ADMIN, HR_ADMIN, PAYROLL_ADMIN
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time)
SELECT 
    r.role_id,
    eo.entity_operation_id,
    CURRENT_TIMESTAMP
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
JOIN auth_operation o ON eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code = 'SUPER_ADMIN'
  AND e.entity_code = 'SHIFT'
  AND o.auth_operation_name IN ('CREATE', 'UPDATE', 'DELETE', 'VIEW_ALL', 'ASSIGN')
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- Verification Query
SELECT 
    r.role_code AS "Role",
    e.entity_code AS "Entity",
    o.auth_operation_name AS "Operation",
    e.entity_code || ':' || o.auth_operation_name AS "Permission String"
FROM auth_role r
JOIN auth_role_entity_operation reo ON r.role_id = reo.role_id
JOIN auth_entity_operation eo ON reo.entity_operation_id = eo.entity_operation_id
JOIN auth_entity e ON eo.entity_id = e.entity_id
JOIN auth_operation o ON eo.auth_operation_id = o.auth_operation_id
WHERE e.entity_code = 'SHIFT'
ORDER BY r.role_code, o.auth_operation_name;
