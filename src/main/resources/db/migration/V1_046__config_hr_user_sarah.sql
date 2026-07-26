-- 1. Ensure 'Sara HR' exists in emp_master. If not, create as EMP002.
INSERT INTO emp_master (emp_no, emp_name, gender, dob, marital_status, created_by)
VALUES ('EMP002', 'Sara HR', 'Female', '1985-01-01', 'Single', 'System')
ON CONFLICT (emp_no) DO NOTHING;

-- 2. Ensure 'sarah.hr' auth_user exists and is linked to the correct emp_no.
-- We use a CTE to find or fallback to EMP002
WITH target_emp AS (
    SELECT emp_no FROM emp_master WHERE emp_name = 'Sara HR'
    UNION
    SELECT 'EMP002' WHERE NOT EXISTS (SELECT 1 FROM emp_master WHERE emp_name = 'Sara HR')
    LIMIT 1
)
INSERT INTO auth_user (emp_no, username, password_hash, is_active, created_by)
SELECT 
    (SELECT emp_no FROM target_emp), 
    'sarah.hr', 
    '$2a$10$eNm5YglSYmSXkKT750HhJeW5TmRuw82bf4JHN/hqLIpXzDDGrFIdO', 
    TRUE, 
    'System'
ON CONFLICT (username) DO UPDATE 
SET emp_no = EXCLUDED.emp_no; -- Ensure link is correct if user already exists

-- 3. Assign HR_ADMIN role to sarah.hr
INSERT INTO auth_user_role (user_id, role_id)
SELECT u.user_id, r.role_id
FROM auth_user u, auth_role r
WHERE u.username = 'sarah.hr' AND r.role_code = 'HR_ADMIN'
ON CONFLICT DO NOTHING;

-- 4. Adopt orphans: Assign 'sarah.hr's employee ID as approver for orphaned PENDING requests.
UPDATE emp_permission
SET approver_emp_no = (SELECT emp_no FROM auth_user WHERE username = 'sarah.hr')
WHERE status = 'PENDING' AND approver_emp_no IS NULL;
