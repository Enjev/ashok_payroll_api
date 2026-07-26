-- Update auth_access_role to add entity_operation_id as per HR_MASTER_SCHEMA
-- This links access roles to specific entity operations

-- Add entity_operation_id column linking to auth_entity_operation
ALTER TABLE auth_access_role 
ADD COLUMN IF NOT EXISTS entity_operation_id INTEGER REFERENCES auth_entity_operation(entity_operation_id);

-- Create index for faster lookups
CREATE INDEX IF NOT EXISTS idx_auth_access_role_entity_op ON auth_access_role(entity_operation_id);

-- Add comment for clarity
COMMENT ON COLUMN auth_access_role.entity_operation_id IS 'Link to AUTH_ENTITY_OPERATION for granular access control';

