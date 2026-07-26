-- ============================================================================
-- V2_023: RECRUITMENT MODULE — RBAC Permissions
-- ============================================================================
-- Entities:       JOB_POSTING, APPLICATION, INTERVIEW, JOB_OFFER
-- Operations:     CREATE, UPDATE, DELETE, VIEW_ALL, VIEW_OWN, APPLY, ASSIGN
-- Roles:          INTERVIEWER (new), ADMIN (existing), SUPER_ADMIN (existing)
-- ============================================================================

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 1: Insert INTERVIEWER role
-- (auth_role.role_code is UNIQUE — ON CONFLICT is safe here)
-- ─────────────────────────────────────────────────────────────────────────────
INSERT INTO auth_role (role_code, role_display_name, role_description, is_active, role_type)
VALUES (
    'INTERVIEWER',
    'Interviewer',
    'Recruitment staff who can manage interviews and view applications',
    true,
    'CLIENT'
)
ON CONFLICT (role_code) DO NOTHING;

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 2: Insert Recruitment Entities
-- (auth_entity.entity_code is UNIQUE — ON CONFLICT is safe here)
-- ─────────────────────────────────────────────────────────────────────────────
INSERT INTO auth_entity (entity_code, entity_name, is_active, created_date_time)
SELECT 'JOB_POSTING', 'Job Posting', true, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM auth_entity WHERE entity_code = 'JOB_POSTING');

INSERT INTO auth_entity (entity_code, entity_name, is_active, created_date_time)
SELECT 'APPLICATION', 'Application', true, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM auth_entity WHERE entity_code = 'APPLICATION');

INSERT INTO auth_entity (entity_code, entity_name, is_active, created_date_time)
SELECT 'INTERVIEW', 'Interview', true, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM auth_entity WHERE entity_code = 'INTERVIEW');

INSERT INTO auth_entity (entity_code, entity_name, is_active, created_date_time)
SELECT 'JOB_OFFER', 'Job Offer', true, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM auth_entity WHERE entity_code = 'JOB_OFFER');

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 3: Ensure required Operations exist
-- (auth_operation has NO unique constraint on name — must use WHERE NOT EXISTS)
-- ─────────────────────────────────────────────────────────────────────────────
INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT 'APPLY', true
WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'APPLY');

INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT 'ASSIGN', true
WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'ASSIGN');

INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT 'CREATE', true
WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'CREATE');

INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT 'UPDATE', true
WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'UPDATE');

INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT 'DELETE', true
WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'DELETE');

INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT 'VIEW_ALL', true
WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'VIEW_ALL');

INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT 'VIEW_OWN', true
WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'VIEW_OWN');

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 4: Create Entity-Operation combos (auth_entity_operation)
-- ─────────────────────────────────────────────────────────────────────────────

-- JOB_POSTING: CREATE, UPDATE, DELETE, VIEW_ALL
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP
FROM auth_entity e
JOIN auth_operation o ON o.auth_operation_name IN ('CREATE', 'UPDATE', 'DELETE', 'VIEW_ALL')
WHERE e.entity_code = 'JOB_POSTING'
  AND NOT EXISTS (
      SELECT 1 FROM auth_entity_operation eo
      WHERE eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id
  );

-- APPLICATION: CREATE, UPDATE, DELETE, VIEW_ALL, VIEW_OWN, APPLY
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP
FROM auth_entity e
JOIN auth_operation o ON o.auth_operation_name IN ('CREATE', 'UPDATE', 'DELETE', 'VIEW_ALL', 'VIEW_OWN', 'APPLY')
WHERE e.entity_code = 'APPLICATION'
  AND NOT EXISTS (
      SELECT 1 FROM auth_entity_operation eo
      WHERE eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id
  );

-- INTERVIEW: CREATE, UPDATE, DELETE, VIEW_ALL, ASSIGN
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP
FROM auth_entity e
JOIN auth_operation o ON o.auth_operation_name IN ('CREATE', 'UPDATE', 'DELETE', 'VIEW_ALL', 'ASSIGN')
WHERE e.entity_code = 'INTERVIEW'
  AND NOT EXISTS (
      SELECT 1 FROM auth_entity_operation eo
      WHERE eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id
  );

-- JOB_OFFER: CREATE, UPDATE, DELETE, VIEW_ALL
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP
FROM auth_entity e
JOIN auth_operation o ON o.auth_operation_name IN ('CREATE', 'UPDATE', 'DELETE', 'VIEW_ALL')
WHERE e.entity_code = 'JOB_OFFER'
  AND NOT EXISTS (
      SELECT 1 FROM auth_entity_operation eo
      WHERE eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id
  );

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 5: Assign Permissions to Roles (auth_role_entity_operation)
-- ─────────────────────────────────────────────────────────────────────────────

-- ── ROLE: INTERVIEWER ──────────────────────────────────────────────────────
--    - JOB_POSTING: VIEW_ALL
--    - APPLICATION: VIEW_ALL, UPDATE
--    - INTERVIEW:   CREATE, UPDATE, DELETE, VIEW_ALL, ASSIGN
--    - JOB_OFFER:   VIEW_ALL
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time)
SELECT r.role_id, eo.entity_operation_id, CURRENT_TIMESTAMP
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
JOIN auth_operation o ON eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code = 'INTERVIEWER'
  AND (
      (e.entity_code = 'JOB_POSTING' AND o.auth_operation_name IN ('VIEW_ALL'))
   OR (e.entity_code = 'APPLICATION' AND o.auth_operation_name IN ('VIEW_ALL', 'UPDATE'))
   OR (e.entity_code = 'INTERVIEW'   AND o.auth_operation_name IN ('CREATE', 'UPDATE', 'DELETE', 'VIEW_ALL', 'ASSIGN'))
   OR (e.entity_code = 'JOB_OFFER'  AND o.auth_operation_name IN ('VIEW_ALL'))
  )
  AND NOT EXISTS (
      SELECT 1 FROM auth_role_entity_operation ex
      WHERE ex.role_id = r.role_id AND ex.entity_operation_id = eo.entity_operation_id
  );

-- ── ROLE: ADMIN — Full access to all recruitment entities ──────────────────
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time)
SELECT r.role_id, eo.entity_operation_id, CURRENT_TIMESTAMP
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
WHERE r.role_code = 'ADMIN'
  AND e.entity_code IN ('JOB_POSTING', 'APPLICATION', 'INTERVIEW', 'JOB_OFFER')
  AND NOT EXISTS (
      SELECT 1 FROM auth_role_entity_operation ex
      WHERE ex.role_id = r.role_id AND ex.entity_operation_id = eo.entity_operation_id
  );

-- ── ROLE: HR_ADMIN — Full access to all recruitment entities ──────────────
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time)
SELECT r.role_id, eo.entity_operation_id, CURRENT_TIMESTAMP
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
WHERE r.role_code = 'HR_ADMIN'
  AND e.entity_code IN ('JOB_POSTING', 'APPLICATION', 'INTERVIEW', 'JOB_OFFER')
  AND NOT EXISTS (
      SELECT 1 FROM auth_role_entity_operation ex
      WHERE ex.role_id = r.role_id AND ex.entity_operation_id = eo.entity_operation_id
  );

-- ── ROLE: SUPER_ADMIN — Full access to all entities ───────────────────────
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time)
SELECT r.role_id, eo.entity_operation_id, CURRENT_TIMESTAMP
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
WHERE r.role_code = 'SUPER_ADMIN'
  AND e.entity_code IN ('JOB_POSTING', 'APPLICATION', 'INTERVIEW', 'JOB_OFFER')
  AND NOT EXISTS (
      SELECT 1 FROM auth_role_entity_operation ex
      WHERE ex.role_id = r.role_id AND ex.entity_operation_id = eo.entity_operation_id
  );

-- ─────────────────────────────────────────────────────────────────────────────
-- VERIFICATION QUERIES (run manually to confirm)
-- ─────────────────────────────────────────────────────────────────────────────
-- SELECT r.role_code, e.entity_code, o.auth_operation_name
-- FROM auth_role_entity_operation reo
-- JOIN auth_role r ON r.role_id = reo.role_id
-- JOIN auth_entity_operation eo ON eo.entity_operation_id = reo.entity_operation_id
-- JOIN auth_entity e ON e.entity_id = eo.entity_id
-- JOIN auth_operation o ON o.auth_operation_id = eo.auth_operation_id
-- WHERE e.entity_code IN ('JOB_POSTING', 'APPLICATION', 'INTERVIEW', 'JOB_OFFER')
-- ORDER BY r.role_code, e.entity_code, o.auth_operation_name;
