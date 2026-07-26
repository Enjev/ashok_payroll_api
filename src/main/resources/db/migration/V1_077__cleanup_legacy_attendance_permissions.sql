-- =========================================================================================
-- CLEANUP LEGACY ATTENDANCE PERMISSIONS
-- Migration: V1_077__cleanup_legacy_attendance_permissions.sql
-- Removes old TAMS-style flat permission keys for ATTENDANCE
-- (VIEW_ATTENDANCE, RECORD_PUNCH, MANAGE_ATTENDANCE) from all roles
-- and deletes them from auth_permission.
-- The new RBAC keys (ATTENDANCE:VIEW_OWN, :VIEW_ALL, :APPLY, :ADMIN) replace these.
-- =========================================================================================

-- Step 1: Remove the old permission assignments from ALL role-permission mappings
DELETE FROM auth_role_permission
WHERE perm_id IN (
    SELECT perm_id FROM auth_permission
    WHERE perm_code IN ('VIEW_ATTENDANCE', 'RECORD_PUNCH', 'MANAGE_ATTENDANCE')
);

-- Step 2: Delete the old permission records themselves
DELETE FROM auth_permission
WHERE perm_code IN ('VIEW_ATTENDANCE', 'RECORD_PUNCH', 'MANAGE_ATTENDANCE');
