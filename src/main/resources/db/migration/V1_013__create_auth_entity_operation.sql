CREATE TABLE auth_entity_operation (
    entity_operation_id SERIAL PRIMARY KEY,
    entity_id INTEGER NOT NULL,
    auth_operation_id INTEGER NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,

    -- Audit fields
    created_at TIMESTAMP,
    created_by INTEGER,
    updated_at TIMESTAMP,
    updated_by INTEGER,

    CONSTRAINT fk_entity_operation_entity FOREIGN KEY (entity_id) REFERENCES "AuthEntity"(entity_id),
    CONSTRAINT fk_entity_operation_operation FOREIGN KEY (auth_operation_id) REFERENCES auth_operation(auth_operation_id)
);

CREATE INDEX idx_auth_entity_operation_entity ON auth_entity_operation(entity_id);
CREATE INDEX idx_auth_entity_operation_operation ON auth_entity_operation(auth_operation_id);
CREATE INDEX idx_auth_entity_operation_active ON auth_entity_operation(is_active);

