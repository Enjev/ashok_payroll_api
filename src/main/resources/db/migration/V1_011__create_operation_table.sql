CREATE TABLE auth_operation (
    auth_operation_id SERIAL PRIMARY KEY,
    auth_operation_name VARCHAR(255) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    
    -- Audit fields
    created_at TIMESTAMP,
    created_by INTEGER,
    updated_at TIMESTAMP,
    updated_by INTEGER
);

CREATE INDEX idx_auth_operation_name ON auth_operation(auth_operation_name);
CREATE INDEX idx_auth_operation_active ON auth_operation(is_active);

