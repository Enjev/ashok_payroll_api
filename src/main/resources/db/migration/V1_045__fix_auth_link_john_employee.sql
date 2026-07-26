-- Link existing auth_user 'john.employee' to existing emp_master 'EMP001'
UPDATE auth_user
SET emp_no = 'EMP001'
WHERE username = 'john.employee';

-- Ensure the user has the EMPLOYEE role
INSERT INTO auth_user_role (user_id, role_id)
SELECT u.user_id, r.role_id
FROM auth_user u, auth_role r
WHERE u.username = 'john.employee' AND r.role_code = 'EMPLOYEE'
ON CONFLICT DO NOTHING;
