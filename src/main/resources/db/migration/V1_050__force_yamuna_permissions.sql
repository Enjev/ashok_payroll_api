-- =====================================================
-- FORCE FIX FOR USER 'YAMUNA' AND EMPLOYEE PERMISSIONS
-- =====================================================

-- 1. Ensure user 'yamuna' has the 'EMPLOYEE' role
INSERT INTO auth_user_role (user_id, role_id)
SELECT 
    u.user_id,
    r.role_id
FROM auth_user u
CROSS JOIN auth_role r
WHERE LOWER(u.username) = 'yamuna' 
  AND r.role_code = 'EMPLOYEE'
  AND NOT EXISTS (
      SELECT 1 FROM auth_user_role aur 
      WHERE aur.user_id = u.user_id AND aur.role_id = r.role_id
  );

-- 2. NUCLEAR OPTION: Delete ALL existing permissions for EMPLOYEE role to start fresh
--    (This fixes any partial/broken state)
DELETE FROM auth_role_entity_operation 
WHERE role_id = (SELECT role_id FROM auth_role WHERE role_code = 'EMPLOYEE');

-- 3. Re-Insert EMPLOYEE Permissions (Strictly defined)
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time)
SELECT 
    r.role_id,
    eo.entity_operation_id,
    CURRENT_TIMESTAMP
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
JOIN auth_operation o ON eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code = 'EMPLOYEE'
  AND (
      -- LEAVE: APPLY, WITHDRAW, VIEW_OWN
      (e.entity_code = 'LEAVE' AND o.auth_operation_name IN ('APPLY', 'WITHDRAW', 'VIEW_OWN'))
      OR
      -- ON_DUTY: APPLY, WITHDRAW, VIEW_OWN
      (e.entity_code = 'ON_DUTY' AND o.auth_operation_name IN ('APPLY', 'WITHDRAW', 'VIEW_OWN'))
      OR
      -- OVERTIME: APPLY, WITHDRAW, VIEW_OWN
      (e.entity_code = 'OVERTIME' AND o.auth_operation_name IN ('APPLY', 'WITHDRAW', 'VIEW_OWN'))
      OR
      -- LEAVE_TYPE: VIEW_ALL
      (e.entity_code = 'LEAVE_TYPE' AND o.auth_operation_name = 'VIEW_ALL')
      OR
      -- HOLIDAY: VIEW_ALL
      (e.entity_code = 'HOLIDAY' AND o.auth_operation_name = 'VIEW_ALL')
      OR
      -- EMPLOYEE: VIEW_OWN
      (e.entity_code = 'EMPLOYEE' AND o.auth_operation_name = 'VIEW_OWN')
  );

-- 4. FORCE UPDATE user/role timestamps to trigger cache invalidation if any
UPDATE auth_role SET updated_date_time = CURRENT_TIMESTAMP WHERE role_code = 'EMPLOYEE';
