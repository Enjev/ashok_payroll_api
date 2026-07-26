-- Add display name column to auth_role table
ALTER TABLE auth_role ADD COLUMN role_display_name VARCHAR(100);

-- Backfill existing roles
UPDATE auth_role SET role_display_name = role_code WHERE role_display_name IS NULL;
