-- =====================================================
-- FIX RBAC PERMISSIONS (Consolidated Migration)
-- =====================================================

-- 1. Insert missing Entities (LEAVE_TYPE, HOLIDAY)
INSERT INTO auth_entity (entity_code, entity_name, is_active, created_date_time)
VALUES 
('LEAVE_TYPE', 'Leave Type', true, CURRENT_TIMESTAMP),
('HOLIDAY', 'Holiday', true, CURRENT_TIMESTAMP)
ON CONFLICT (entity_code) DO NOTHING;

-- 2. Insert Permissions for LEAVE_TYPE (Create, Update, Delete, View All)
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time)
SELECT 
    e.entity_id,
    o.auth_operation_id,
    true,
    CURRENT_TIMESTAMP
FROM auth_entity e
JOIN auth_operation o ON o.auth_operation_name IN ('CREATE', 'UPDATE', 'DELETE', 'VIEW_ALL')
WHERE e.entity_code = 'LEAVE_TYPE'
  AND NOT EXISTS (
    SELECT 1 FROM auth_entity_operation eo 
    WHERE eo.entity_id = e.entity_id 
    AND eo.auth_operation_id = o.auth_operation_id
  );

-- 3. Insert Permissions for HOLIDAY (Create, Update, Delete, View All)
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time)
SELECT 
    e.entity_id,
    o.auth_operation_id,
    true,
    CURRENT_TIMESTAMP
FROM auth_entity e
JOIN auth_operation o ON o.auth_operation_name IN ('CREATE', 'UPDATE', 'DELETE', 'VIEW_ALL')
WHERE e.entity_code = 'HOLIDAY'
  AND NOT EXISTS (
    SELECT 1 FROM auth_entity_operation eo 
    WHERE eo.entity_id = e.entity_id 
    AND eo.auth_operation_id = o.auth_operation_id
  );

-- 4. ASSIGN DEFAULT PERMISSIONS TO ROLES

-- ROLE: EMPLOYEE
-- Needs: APPLY, WITHDRAW, VIEW_OWN for Leave, OnDuty, Overtime
-- Needs: VIEW_OWN for Employee
-- Needs: VIEW_ALL for Holidays, Leave Types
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
      -- Leave, OnDuty, Overtime: Apply, Withdraw, View Own
      (e.entity_code IN ('LEAVE', 'ON_DUTY', 'OVERTIME') 
       AND o.auth_operation_name IN ('APPLY', 'WITHDRAW', 'VIEW_OWN'))
      OR
      -- Employee: View Own
      (e.entity_code = 'EMPLOYEE' AND o.auth_operation_name = 'VIEW_OWN')
      OR
      -- Public modules: View All
      (e.entity_code IN ('HOLIDAY', 'LEAVE_TYPE') AND o.auth_operation_name = 'VIEW_ALL')
  )
  AND NOT EXISTS (
      SELECT 1 FROM auth_role_entity_operation existing 
      WHERE existing.role_id = r.role_id 
      AND existing.entity_operation_id = eo.entity_operation_id
  );

-- ROLE: HR_ADMIN
-- Needs: EVERYTHING for Leave, OnDuty, Overtime, Employee, Holiday, LeaveType
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time)
SELECT 
    r.role_id,
    eo.entity_operation_id,
    CURRENT_TIMESTAMP
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
WHERE r.role_code = 'HR_ADMIN'
  AND e.entity_code IN ('LEAVE', 'ON_DUTY', 'OVERTIME', 'EMPLOYEE', 'HOLIDAY', 'LEAVE_TYPE')
  AND NOT EXISTS (
      SELECT 1 FROM auth_role_entity_operation existing 
      WHERE existing.role_id = r.role_id 
      AND existing.entity_operation_id = eo.entity_operation_id
  );

-- ROLE: SUPER_ADMIN
-- Needs: EVERYTHING
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time)
SELECT 
    r.role_id,
    eo.entity_operation_id,
    CURRENT_TIMESTAMP
FROM auth_role r
CROSS JOIN auth_entity_operation eo
WHERE r.role_code = 'SUPER_ADMIN'
  AND NOT EXISTS (
      SELECT 1 FROM auth_role_entity_operation existing 
      WHERE existing.role_id = r.role_id 
      AND existing.entity_operation_id = eo.entity_operation_id
  );
