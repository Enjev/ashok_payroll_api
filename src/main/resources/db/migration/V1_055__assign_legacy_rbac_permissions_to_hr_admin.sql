-- =========================================================================================
-- ASSIGN LEGACY RBAC PERMISSIONS TO HR_ADMIN
-- Migration: V1_055__assign_legacy_rbac_permissions_to_hr_admin.sql
-- =========================================================================================
-- The Website Settings pages use the OLD permission system (auth_permission table)
-- HR_ADMIN needs these legacy permissions to manage RBAC settings

-- Assign all Role, Permission, User management permissions to HR_ADMIN
INSERT INTO auth_role_permission (role_id, perm_id)
SELECT 
    r.role_id,
    p.perm_id
FROM auth_role r
CROSS JOIN auth_permission p
WHERE r.role_code = 'HR_ADMIN'
  AND p.perm_code IN (
      -- User Management (needed for VIEW_USERS check)
      'USER_CREATE', 'USER_READ', 'USER_UPDATE', 'USER_DELETE',
      
      -- Role Management (needed for MANAGE_ROLES check)
      'ROLE_CREATE', 'ROLE_READ', 'ROLE_UPDATE', 'ROLE_DELETE', 'ROLE_ASSIGN',
      
      -- Permission Management
      'PERMISSION_CREATE', 'PERMISSION_READ', 'PERMISSION_UPDATE', 'PERMISSION_DELETE', 'PERMISSION_ASSIGN',
      
      -- Master Data (for payroll settings pages)
      'MASTER_CREATE', 'MASTER_READ', 'MASTER_UPDATE', 'MASTER_DELETE'
  )
ON CONFLICT DO NOTHING;

-- Verification: Show all legacy permissions for HR_ADMIN
SELECT 
    r.role_code AS "Role",
    p.perm_group AS "Permission Group",
    p.perm_code AS "Permission Code",
    p.description AS "Description"
FROM auth_role r
JOIN auth_role_permission rp ON r.role_id = rp.role_id
JOIN auth_permission p ON rp.perm_id = p.perm_id
WHERE r.role_code = 'HR_ADMIN'
ORDER BY p.perm_group, p.perm_code;
