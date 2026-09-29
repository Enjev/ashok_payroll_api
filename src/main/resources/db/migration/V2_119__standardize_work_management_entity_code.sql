-- V2_119 — Standardize the Work Management entity code to WORK_MANAGEMENT.
--
-- Prod carries a UI-created entity with code 'work-management' (lowercase,
-- hyphenated) while V2_117 seeded 'WORK_MANAGEMENT' and every code string
-- (frontend gates, @PreAuthorize, V2_117/V2_118 grants) uses WORK_MANAGEMENT:*.
-- Without this rename prod would end up with two Work Management entities and
-- every WORK_MANAGEMENT:* authority would be dead there.
--
-- STEP 1: rename when only the hyphenated spelling exists (prod today).
-- STEP 2: merge when both exist (V2_117 applied before this migration):
--         move pairs and role grants onto WORK_MANAGEMENT, drop the old row.
-- Idempotent: every step is a no-op once the code is standardized.

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 1: plain rename
-- ─────────────────────────────────────────────────────────────────────────────
UPDATE auth_entity
SET entity_code = 'WORK_MANAGEMENT',
    entity_name = 'Work Management'
WHERE LOWER(entity_code) = 'work-management'
  AND NOT EXISTS (SELECT 1 FROM auth_entity e2 WHERE e2.entity_code = 'WORK_MANAGEMENT');

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 2: merge path (only effective while both entity rows exist)
-- ─────────────────────────────────────────────────────────────────────────────

-- 2a. role grants on old pairs that have an operation-name twin on the new
--     entity are copied across, then removed from the old pair
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT reo.role_id, newp.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_entity old_e
JOIN auth_entity_operation oldp ON oldp.entity_id = old_e.entity_id
JOIN auth_operation o ON o.auth_operation_id = oldp.auth_operation_id
JOIN auth_entity new_e ON new_e.entity_code = 'WORK_MANAGEMENT'
JOIN auth_entity_operation newp ON newp.entity_id = new_e.entity_id
                               AND newp.auth_operation_id = o.auth_operation_id
JOIN auth_role_entity_operation reo ON reo.entity_operation_id = oldp.entity_operation_id
WHERE LOWER(old_e.entity_code) = 'work-management'
  AND NOT EXISTS (SELECT 1 FROM auth_role_entity_operation x
                  WHERE x.role_id = reo.role_id
                    AND x.entity_operation_id = newp.entity_operation_id);

DELETE FROM auth_role_entity_operation reo
USING auth_entity old_e, auth_entity_operation oldp, auth_operation o,
      auth_entity new_e, auth_entity_operation newp
WHERE reo.entity_operation_id = oldp.entity_operation_id
  AND oldp.entity_id = old_e.entity_id
  AND LOWER(old_e.entity_code) = 'work-management'
  AND o.auth_operation_id = oldp.auth_operation_id
  AND new_e.entity_code = 'WORK_MANAGEMENT'
  AND newp.entity_id = new_e.entity_id
  AND newp.auth_operation_id = o.auth_operation_id;

-- 2b. remaining old pairs (no twin) are repointed onto the new entity
UPDATE auth_entity_operation oldp
SET entity_id = new_e.entity_id
FROM auth_entity old_e, auth_entity new_e
WHERE oldp.entity_id = old_e.entity_id
  AND LOWER(old_e.entity_code) = 'work-management'
  AND new_e.entity_code = 'WORK_MANAGEMENT';

-- 2c. drop the drained hyphenated entity row
DELETE FROM auth_entity
WHERE LOWER(entity_code) = 'work-management'
  AND EXISTS (SELECT 1 FROM auth_entity e2 WHERE e2.entity_code = 'WORK_MANAGEMENT')
  AND NOT EXISTS (SELECT 1 FROM auth_entity_operation p WHERE p.entity_id = auth_entity.entity_id);
