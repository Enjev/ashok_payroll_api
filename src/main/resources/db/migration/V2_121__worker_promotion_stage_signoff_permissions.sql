-- V2_121 — Per-stage sign-off permissions for the Worker Promotion approval chain.
--
-- The four-tier chain (L1 Supervisor -> L2 HOD -> L3 GM -> L4 MD) shared two gates:
-- WORKER_PROMOTION:REVIEW signed off at L1-L3 and WORKER_PROMOTION:APPROVE at L4, while the
-- endpoint itself also accepted coarse authorities (EMPLOYEE:UPDATE, WORKER:APPLY). Any
-- reviewer holding REVIEW — a supervisor, say — saw HOD Sign-off / GM Sign-off / MD Approve
-- buttons on every request standing at those stages, and the backend let them act there.
--
-- Each stage now owns its operation on the WORKER_PROMOTION entity:
--   APPROVE      L1 supervisor sign-off (repurposed from the old coarse approve)
--   APPROVE_HOD  L2 HOD sign-off
--   APPROVE_GM   L3 GM sign-off
--   APPROVE_MD   L4 MD final approval
-- granted to the role whose stage it is, plus Admin as break-glass. The backend enforces the
-- same mapping in WorkerGradePromotionServiceImpl.processApproval, and because APPROVE now
-- means L1 only, STEP 4 strips it from every role that is not part of the supervisor stage.
--
-- Role matching is case-insensitive (UPPER(role_code)) as in V2_118, since UI-created roles
-- carry title-case codes ('Supervisor', 'HOD', ...).

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 1: operations (auth_operation has no unique constraint on name -> NOT EXISTS)
-- ─────────────────────────────────────────────────────────────────────────────
INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT v.op_name, true
FROM (VALUES ('APPROVE_HOD'), ('APPROVE_GM'), ('APPROVE_MD')) AS v(op_name)
WHERE NOT EXISTS (SELECT 1 FROM auth_operation o WHERE o.auth_operation_name = v.op_name);

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 2: catalogue pairs on the WORKER_PROMOTION entity
-- ─────────────────────────────────────────────────────────────────────────────
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active)
SELECT e.entity_id, o.auth_operation_id, true
FROM (VALUES ('APPROVE_HOD'), ('APPROVE_GM'), ('APPROVE_MD')) AS v(op_name)
JOIN auth_entity e ON e.entity_code = 'WORKER_PROMOTION'
JOIN LATERAL (SELECT ao.auth_operation_id FROM auth_operation ao
              WHERE ao.auth_operation_name = v.op_name
              ORDER BY ao.auth_operation_id LIMIT 1) o ON true
WHERE NOT EXISTS (SELECT 1 FROM auth_entity_operation eo
                  WHERE eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id);

SELECT setval(
    pg_get_serial_sequence('auth_operation', 'auth_operation_id'),
    GREATEST(COALESCE((SELECT MAX(auth_operation_id) FROM auth_operation), 0), 1),
    true);
SELECT setval(
    pg_get_serial_sequence('auth_entity_operation', 'entity_operation_id'),
    GREATEST(COALESCE((SELECT MAX(entity_operation_id) FROM auth_entity_operation), 0), 1),
    true);

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 3: stage -> role grants (Admin keeps break-glass at every stage)
-- ─────────────────────────────────────────────────────────────────────────────
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM (VALUES
        ('SUPERVISOR', 'APPROVE'),
        ('HOD',        'APPROVE_HOD'),
        ('GM',         'APPROVE_GM'),
        ('MD',         'APPROVE_MD'),
        ('ADMIN',      'APPROVE'),
        ('ADMIN',      'APPROVE_HOD'),
        ('ADMIN',      'APPROVE_GM'),
        ('ADMIN',      'APPROVE_MD')
     ) AS p(role_code, op_name)
JOIN auth_role r ON UPPER(r.role_code) = p.role_code
JOIN auth_entity e ON e.entity_code = 'WORKER_PROMOTION'
JOIN auth_operation o ON o.auth_operation_name = p.op_name
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 4: APPROVE means L1 only now — strip it from roles outside the supervisor stage
-- ─────────────────────────────────────────────────────────────────────────────
DELETE FROM auth_role_entity_operation reo
USING auth_role r, auth_entity_operation eo, auth_entity e, auth_operation o
WHERE reo.role_id = r.role_id
  AND reo.entity_operation_id = eo.entity_operation_id
  AND eo.entity_id = e.entity_id
  AND eo.auth_operation_id = o.auth_operation_id
  AND e.entity_code = 'WORKER_PROMOTION'
  AND o.auth_operation_name = 'APPROVE'
  AND UPPER(r.role_code) NOT IN ('SUPERVISOR', 'ADMIN');
