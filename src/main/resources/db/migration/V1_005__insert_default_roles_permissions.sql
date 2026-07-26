-- Insert Default Roles and Permissions

-- Insert Roles
INSERT INTO auth_role (role_code, role_description, is_active) VALUES
('SUPER_ADMIN', 'Super Administrator with full system access', true),
('HR_ADMIN', 'HR Administrator', true),
('HR_MANAGER', 'HR Manager', true),
('EMPLOYEE', 'Regular Employee', true),
('PAYROLL_ADMIN', 'Payroll Administrator', true),
('FINANCE_MANAGER', 'Finance Manager', true)
ON CONFLICT (role_code) DO NOTHING;

-- Insert Permissions
INSERT INTO auth_permission (perm_code, perm_group, description) VALUES
-- Employee Management
('EMPLOYEE_CREATE', 'EMPLOYEE', 'Create new employees'),
('EMPLOYEE_READ', 'EMPLOYEE', 'View employee details'),
('EMPLOYEE_UPDATE', 'EMPLOYEE', 'Update employee information'),
('EMPLOYEE_DELETE', 'EMPLOYEE', 'Delete employees'),
('EMPLOYEE_LIST', 'EMPLOYEE', 'List all employees'),

-- Master Data Management
('MASTER_CREATE', 'MASTER_DATA', 'Create master data'),
('MASTER_READ', 'MASTER_DATA', 'View master data'),
('MASTER_UPDATE', 'MASTER_DATA', 'Update master data'),
('MASTER_DELETE', 'MASTER_DATA', 'Delete master data'),

-- User Management
('USER_CREATE', 'USER', 'Create new users'),
('USER_READ', 'USER', 'View user details'),
('USER_UPDATE', 'USER', 'Update user information'),
('USER_DELETE', 'USER', 'Delete users'),

-- Role Management
('ROLE_CREATE', 'ROLE', 'Create new roles'),
('ROLE_READ', 'ROLE', 'View role details'),
('ROLE_UPDATE', 'ROLE', 'Update role information'),
('ROLE_DELETE', 'ROLE', 'Delete roles'),
('ROLE_ASSIGN', 'ROLE', 'Assign roles to users'),

-- Permission Management
('PERMISSION_CREATE', 'PERMISSION', 'Create new permissions'),
('PERMISSION_READ', 'PERMISSION', 'View permission details'),
('PERMISSION_UPDATE', 'PERMISSION', 'Update permission information'),
('PERMISSION_DELETE', 'PERMISSION', 'Delete permissions'),
('PERMISSION_ASSIGN', 'PERMISSION', 'Assign permissions to roles'),

-- Payroll Management
('PAYROLL_CREATE', 'PAYROLL', 'Create payroll entries'),
('PAYROLL_READ', 'PAYROLL', 'View payroll information'),
('PAYROLL_UPDATE', 'PAYROLL', 'Update payroll entries'),
('PAYROLL_DELETE', 'PAYROLL', 'Delete payroll entries'),
('PAYROLL_PROCESS', 'PAYROLL', 'Process payroll'),

-- Reports
('REPORT_VIEW', 'REPORT', 'View reports'),
('REPORT_EXPORT', 'REPORT', 'Export reports'),

-- System Settings
('SYSTEM_CONFIG', 'SYSTEM', 'Configure system settings')
ON CONFLICT (perm_code) DO NOTHING;

-- Assign Permissions to SUPER_ADMIN (all permissions)
INSERT INTO auth_role_permission (role_id, perm_id)
SELECT r.role_id, p.perm_id
FROM auth_role r
CROSS JOIN auth_permission p
WHERE r.role_code = 'SUPER_ADMIN'
ON CONFLICT DO NOTHING;

-- Assign Permissions to HR_ADMIN
INSERT INTO auth_role_permission (role_id, perm_id)
SELECT r.role_id, p.perm_id
FROM auth_role r
CROSS JOIN auth_permission p
WHERE r.role_code = 'HR_ADMIN'
AND p.perm_code IN (
    'EMPLOYEE_CREATE', 'EMPLOYEE_READ', 'EMPLOYEE_UPDATE', 'EMPLOYEE_DELETE', 'EMPLOYEE_LIST',
    'MASTER_CREATE', 'MASTER_READ', 'MASTER_UPDATE', 'MASTER_DELETE',
    'USER_CREATE', 'USER_READ', 'USER_UPDATE',
    'REPORT_VIEW', 'REPORT_EXPORT'
)
ON CONFLICT DO NOTHING;

-- Assign Permissions to HR_MANAGER
INSERT INTO auth_role_permission (role_id, perm_id)
SELECT r.role_id, p.perm_id
FROM auth_role r
CROSS JOIN auth_permission p
WHERE r.role_code = 'HR_MANAGER'
AND p.perm_code IN (
    'EMPLOYEE_CREATE', 'EMPLOYEE_READ', 'EMPLOYEE_UPDATE', 'EMPLOYEE_LIST',
    'MASTER_READ',
    'USER_READ',
    'REPORT_VIEW', 'REPORT_EXPORT'
)
ON CONFLICT DO NOTHING;

-- Assign Permissions to EMPLOYEE (read-only access to own data)
INSERT INTO auth_role_permission (role_id, perm_id)
SELECT r.role_id, p.perm_id
FROM auth_role r
CROSS JOIN auth_permission p
WHERE r.role_code = 'EMPLOYEE'
AND p.perm_code IN (
    'EMPLOYEE_READ',
    'MASTER_READ'
)
ON CONFLICT DO NOTHING;

-- Assign Permissions to PAYROLL_ADMIN
INSERT INTO auth_role_permission (role_id, perm_id)
SELECT r.role_id, p.perm_id
FROM auth_role r
CROSS JOIN auth_permission p
WHERE r.role_code = 'PAYROLL_ADMIN'
AND p.perm_code IN (
    'EMPLOYEE_READ', 'EMPLOYEE_LIST',
    'PAYROLL_CREATE', 'PAYROLL_READ', 'PAYROLL_UPDATE', 'PAYROLL_DELETE', 'PAYROLL_PROCESS',
    'MASTER_READ',
    'REPORT_VIEW', 'REPORT_EXPORT'
)
ON CONFLICT DO NOTHING;

-- Assign Permissions to FINANCE_MANAGER
INSERT INTO auth_role_permission (role_id, perm_id)
SELECT r.role_id, p.perm_id
FROM auth_role r
CROSS JOIN auth_permission p
WHERE r.role_code = 'FINANCE_MANAGER'
AND p.perm_code IN (
    'EMPLOYEE_READ', 'EMPLOYEE_LIST',
    'PAYROLL_READ', 'PAYROLL_PROCESS',
    'MASTER_READ',
    'REPORT_VIEW', 'REPORT_EXPORT'
)
ON CONFLICT DO NOTHING;

