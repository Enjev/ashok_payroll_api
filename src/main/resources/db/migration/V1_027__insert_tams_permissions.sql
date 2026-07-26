-- TAMS: Insert new permissions for TAMS module

-- Insert TAMS Permissions (using naming convention matching controllers)
INSERT INTO auth_permission (perm_code, perm_group, description) VALUES
-- Leave Management
('VIEW_LEAVE', 'LEAVE', 'View leave information'),
('APPLY_LEAVE', 'LEAVE', 'Apply for leave'),
('APPROVE_LEAVE', 'LEAVE', 'Approve/reject leave requests'),
('MANAGE_LEAVE', 'LEAVE', 'Manage leave balances and settings'),

-- Attendance Management
('VIEW_ATTENDANCE', 'ATTENDANCE', 'View attendance information'),
('RECORD_PUNCH', 'ATTENDANCE', 'Record attendance punches'),
('MANAGE_ATTENDANCE', 'ATTENDANCE', 'Manage attendance settings and rosters'),

-- Overtime Management
('APPLY_OVERTIME', 'OVERTIME', 'Apply for overtime'),
('APPROVE_OVERTIME', 'OVERTIME', 'Approve/reject overtime requests'),

-- Permission/On-Duty Management
('APPLY_PERMISSION', 'PERMISSION', 'Apply for permission/on-duty'),
('APPROVE_PERMISSION', 'PERMISSION', 'Approve/reject permission requests')
ON CONFLICT (perm_code) DO NOTHING;

-- Assign TAMS permissions to SUPER_ADMIN
INSERT INTO auth_role_permission (role_id, perm_id)
SELECT r.role_id, p.perm_id
FROM auth_role r
CROSS JOIN auth_permission p
WHERE r.role_code = 'SUPER_ADMIN'
AND p.perm_code IN (
    'VIEW_LEAVE', 'APPLY_LEAVE', 'APPROVE_LEAVE', 'MANAGE_LEAVE',
    'VIEW_ATTENDANCE', 'RECORD_PUNCH', 'MANAGE_ATTENDANCE',
    'APPLY_OVERTIME', 'APPROVE_OVERTIME',
    'APPLY_PERMISSION', 'APPROVE_PERMISSION'
)
ON CONFLICT DO NOTHING;

-- Assign TAMS permissions to HR_ADMIN
INSERT INTO auth_role_permission (role_id, perm_id)
SELECT r.role_id, p.perm_id
FROM auth_role r
CROSS JOIN auth_permission p
WHERE r.role_code = 'HR_ADMIN'
AND p.perm_code IN (
    'VIEW_LEAVE', 'APPLY_LEAVE', 'APPROVE_LEAVE', 'MANAGE_LEAVE',
    'VIEW_ATTENDANCE', 'RECORD_PUNCH', 'MANAGE_ATTENDANCE',
    'APPLY_OVERTIME', 'APPROVE_OVERTIME',
    'APPLY_PERMISSION', 'APPROVE_PERMISSION'
)
ON CONFLICT DO NOTHING;

-- Assign TAMS permissions to HR_MANAGER
INSERT INTO auth_role_permission (role_id, perm_id)
SELECT r.role_id, p.perm_id
FROM auth_role r
CROSS JOIN auth_permission p
WHERE r.role_code = 'HR_MANAGER'
AND p.perm_code IN (
    'VIEW_LEAVE', 'APPLY_LEAVE', 'APPROVE_LEAVE',
    'VIEW_ATTENDANCE', 'RECORD_PUNCH', 'MANAGE_ATTENDANCE',
    'APPLY_OVERTIME', 'APPROVE_OVERTIME',
    'APPLY_PERMISSION', 'APPROVE_PERMISSION'
)
ON CONFLICT DO NOTHING;

-- Assign TAMS permissions to EMPLOYEE (self-service)
INSERT INTO auth_role_permission (role_id, perm_id)
SELECT r.role_id, p.perm_id
FROM auth_role r
CROSS JOIN auth_permission p
WHERE r.role_code = 'EMPLOYEE'
AND p.perm_code IN (
    'VIEW_LEAVE', 'APPLY_LEAVE',
    'VIEW_ATTENDANCE', 'RECORD_PUNCH',
    'APPLY_OVERTIME',
    'APPLY_PERMISSION'
)
ON CONFLICT DO NOTHING;

-- Assign TAMS permissions to PAYROLL_ADMIN (view only for payroll processing)
INSERT INTO auth_role_permission (role_id, perm_id)
SELECT r.role_id, p.perm_id
FROM auth_role r
CROSS JOIN auth_permission p
WHERE r.role_code = 'PAYROLL_ADMIN'
AND p.perm_code IN (
    'VIEW_LEAVE',
    'VIEW_ATTENDANCE',
    'APPLY_OVERTIME', 'APPROVE_OVERTIME'
)
ON CONFLICT DO NOTHING;

