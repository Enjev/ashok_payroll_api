-- =========================================================================================
-- ADD MASTER RBAC PERMISSIONS
-- Migration: V1_103__add_master_rbac_permissions.sql
-- Purpose: Create MASTER entity and assign CRUD permissions to admin roles.
--          MasterDataController requires MASTER:VIEW_ALL/CREATE/UPDATE/DELETE authorities,
--          but the entity/operations were never created or assigned.
-- =========================================================================================

-- Step 1: Create MASTER entity
INSERT INTO auth_entity (entity_code, entity_name, is_active, created_date_time)
VALUES ('MASTER', 'Master Data', true, CURRENT_TIMESTAMP)
ON CONFLICT (entity_code) DO NOTHING;

-- Step 2: Ensure required operations exist
INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT 'VIEW_ALL', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'VIEW_ALL');

INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT 'CREATE', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'CREATE');

INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT 'UPDATE', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'UPDATE');

INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT 'DELETE', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'DELETE');

-- Step 3: Create entity-operation mappings for MASTER
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP, 'SYSTEM'
FROM auth_entity e
CROSS JOIN auth_operation o
WHERE e.entity_code = 'MASTER'
  AND o.auth_operation_name IN ('VIEW_ALL', 'CREATE', 'UPDATE', 'DELETE')
ON CONFLICT DO NOTHING;

-- Step 4: Assign MASTER permissions to admin roles
-- SUPER_ADMIN gets full access
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time)
SELECT r.role_id, eo.entity_operation_id, CURRENT_TIMESTAMP
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
JOIN auth_operation o ON eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code = 'SUPER_ADMIN'
  AND e.entity_code = 'MASTER'
  AND o.auth_operation_name IN ('VIEW_ALL', 'CREATE', 'UPDATE', 'DELETE')
ON CONFLICT DO NOTHING;

-- HR_ADMIN gets full access (matches legacy MASTER_CREATE/READ/UPDATE/DELETE)
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time)
SELECT r.role_id, eo.entity_operation_id, CURRENT_TIMESTAMP
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
JOIN auth_operation o ON eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code = 'HR_ADMIN'
  AND e.entity_code = 'MASTER'
  AND o.auth_operation_name IN ('VIEW_ALL', 'CREATE', 'UPDATE', 'DELETE')
ON CONFLICT DO NOTHING;

-- PAYROLL_ADMIN gets read-only access (matches legacy MASTER_READ)
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time)
SELECT r.role_id, eo.entity_operation_id, CURRENT_TIMESTAMP
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
JOIN auth_operation o ON eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code = 'PAYROLL_ADMIN'
  AND e.entity_code = 'MASTER'
  AND o.auth_operation_name = 'VIEW_ALL'
ON CONFLICT DO NOTHING;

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
WHERE e.entity_code = 'MASTER'
ORDER BY r.role_code, o.auth_operation_name;
