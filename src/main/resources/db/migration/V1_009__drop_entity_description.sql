-- Drop entity_description column from sys_entity table
ALTER TABLE sys_entity DROP COLUMN IF EXISTS entity_description;
