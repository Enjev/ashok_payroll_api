-- AUTH_ACCESS_ROLE: Access role management table
-- This table stores access roles that can be assigned to users
CREATE TABLE auth_access_role (
    access_id SERIAL PRIMARY KEY,
    access_role_name VARCHAR(100) NOT NULL,
    role_id INTEGER NOT NULL REFERENCES auth_role(role_id) ON DELETE RESTRICT,
    is_active BOOLEAN DEFAULT TRUE NOT NULL,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_auth_access_role_name ON auth_access_role(access_role_name);
CREATE INDEX idx_auth_access_role_role_id ON auth_access_role(role_id);
CREATE INDEX idx_auth_access_role_active ON auth_access_role(is_active);

