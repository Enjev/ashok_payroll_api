-- Add role_type to auth_role table
ALTER TABLE auth_role ADD COLUMN role_type VARCHAR(50);

-- Update existing roles (optional, but good practice)
UPDATE auth_role SET role_type = 'SYSTEM' WHERE role_code IN ('SUPER_ADMIN', 'HR_ADMIN', 'EMPLOYEE');
