-- =========================================================================================
-- ASSIGN WEBSITE_SETTINGS PERMISSIONS TO HR_ADMIN
-- Migration: V1_054__assign_website_settings_to_hr_admin.sql
-- =========================================================================================
-- This gives HR_ADMIN full access to both Payroll Settings and Website Settings

-- Assign all WEBSITE_SETTINGS permissions to HR_ADMIN
-- (VIEW_ALL, CREATE, UPDATE, DELETE)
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
WHERE r.role_code = 'HR_ADMIN'
  AND e.entity_code = 'WEBSITE_SETTINGS'
  AND o.auth_operation_name IN ('VIEW_ALL', 'CREATE', 'UPDATE', 'DELETE')
ON CONFLICT DO NOTHING;

-- Verification: Show all permissions for HR_ADMIN on both settings modules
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
WHERE r.role_code = 'HR_ADMIN'
  AND e.entity_code IN ('PAYROLL_SETTINGS', 'WEBSITE_SETTINGS')
ORDER BY e.entity_code, o.auth_operation_name;
