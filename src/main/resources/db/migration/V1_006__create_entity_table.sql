CREATE TABLE sys_entity (
    entity_id SERIAL PRIMARY KEY,
    entity_code VARCHAR(100) NOT NULL UNIQUE,
    entity_name VARCHAR(255) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    
    -- Audit fields
    created_at TIMESTAMP,
    created_by INTEGER,
    updated_at TIMESTAMP,
    updated_by INTEGER
);

CREATE INDEX idx_entity_code ON sys_entity(entity_code);
CREATE INDEX idx_entity_active ON sys_entity(is_active);
