-- Create junction table to link roles to entity-operations
-- This replaces the auth_role_permission system with auth_role_entity_operation

CREATE TABLE IF NOT EXISTS auth_role_entity_operation (
    reo_id SERIAL PRIMARY KEY,
    role_id INTEGER NOT NULL REFERENCES auth_role(role_id) ON DELETE CASCADE,
    entity_operation_id INTEGER NOT NULL REFERENCES auth_entity_operation(entity_operation_id) ON DELETE CASCADE,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,
    CONSTRAINT unique_role_entity_operation UNIQUE (role_id, entity_operation_id)
);

CREATE INDEX idx_role_entity_operation_role ON auth_role_entity_operation(role_id);
CREATE INDEX idx_role_entity_operation_entity_op ON auth_role_entity_operation(entity_operation_id);

COMMENT ON TABLE auth_role_entity_operation IS 'Junction table linking roles to entity-operations for granular access control';
