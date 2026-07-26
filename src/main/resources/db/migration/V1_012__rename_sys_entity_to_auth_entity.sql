-- Rename existing entity table to AuthEntity (case-sensitive). Handles prior names.
ALTER TABLE IF EXISTS auth_entity RENAME TO "AuthEntity";
ALTER TABLE IF EXISTS sys_entity RENAME TO "AuthEntity";

-- Rename indexes if they exist
ALTER INDEX IF EXISTS idx_auth_entity_code RENAME TO idx_AuthEntity_code;
ALTER INDEX IF EXISTS idx_auth_entity_active RENAME TO idx_AuthEntity_active;
ALTER INDEX IF EXISTS idx_entity_code RENAME TO idx_AuthEntity_code;
ALTER INDEX IF EXISTS idx_entity_active RENAME TO idx_AuthEntity_active;

-- Rename sequence if it exists (for serial/identity)
ALTER SEQUENCE IF EXISTS auth_entity_id_seq RENAME TO "AuthEntity_entity_id_seq";
ALTER SEQUENCE IF EXISTS sys_entity_entity_id_seq RENAME TO "AuthEntity_entity_id_seq";

