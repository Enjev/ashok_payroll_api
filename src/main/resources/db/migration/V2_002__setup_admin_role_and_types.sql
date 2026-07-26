-- Insert ADMIN role if it doesn't exist
INSERT INTO auth_role (role_code, role_display_name, role_description, is_active, role_type) 
VALUES ('ADMIN', 'Administrator', 'General Administrator with broad access', true, 'CLIENT')
ON CONFLICT (role_code) DO UPDATE SET role_type = 'CLIENT';

-- Update SUPER_ADMIN role type
UPDATE auth_role SET role_type = 'SYSTEM' WHERE role_code = 'SUPER_ADMIN';

-- Update other roles to CLIENT by default if not already set
UPDATE auth_role SET role_type = 'CLIENT' WHERE role_type IS NULL;
