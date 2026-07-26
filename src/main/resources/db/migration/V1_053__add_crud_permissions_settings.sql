-- =========================================================================================
-- ADD FULL CRUD PERMISSIONS FOR PAYROLL_SETTINGS AND WEBSITE_SETTINGS
-- Migration: V1_053__add_crud_permissions_settings.sql
-- =========================================================================================

-- Step 1: Create entity-operation mappings for CREATE, UPDATE, DELETE
-- (These operations should already exist from previous migrations)
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT 
    e.entity_id,
    o.auth_operation_id,
    true,
    CURRENT_TIMESTAMP,
    'SYSTEM'
FROM auth_entity e
CROSS JOIN auth_operation o
WHERE e.entity_code IN ('PAYROLL_SETTINGS', 'WEBSITE_SETTINGS')
  AND o.auth_operation_name IN ('CREATE', 'UPDATE', 'DELETE')
ON CONFLICT DO NOTHING;

-- Step 2: Assign PAYROLL_SETTINGS CRUD permissions to HR_ADMIN and SUPER_ADMIN
-- (HR_ADMIN can manage payroll settings)
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time, created_by)
SELECT 
    r.role_id,
    eo.entity_operation_id,
    CURRENT_TIMESTAMP,
    'SYSTEM'
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
JOIN auth_operation o ON eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code IN ('HR_ADMIN', 'SUPER_ADMIN')
  AND e.entity_code = 'PAYROLL_SETTINGS'
  AND o.auth_operation_name IN ('CREATE', 'UPDATE', 'DELETE')
ON CONFLICT DO NOTHING;

-- Step 3: Assign WEBSITE_SETTINGS CRUD permissions to SUPER_ADMIN only
-- (Only SUPER_ADMIN can manage RBAC settings)
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time, created_by)
SELECT 
    r.role_id,
    eo.entity_operation_id,
    CURRENT_TIMESTAMP,
    'SYSTEM'
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
JOIN auth_operation o ON eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code = 'SUPER_ADMIN'
  AND e.entity_code = 'WEBSITE_SETTINGS'
  AND o.auth_operation_name IN ('CREATE', 'UPDATE', 'DELETE')
ON CONFLICT DO NOTHING;

-- Verification Query: Check all permissions for both modules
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
WHERE e.entity_code IN ('PAYROLL_SETTINGS', 'WEBSITE_SETTINGS')
ORDER BY r.role_code, e.entity_code, o.auth_operation_name;
