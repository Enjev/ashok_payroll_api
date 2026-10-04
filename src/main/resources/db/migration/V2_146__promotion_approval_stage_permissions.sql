-- V2_146 — Stage permissions for the employee promotion approval chain (HOD -> GM -> MD).
--
-- New entity PROMOTION_APPROVAL with one operation per stage, same naming as the worker promotion
-- chain (V2_121):  PROMOTION_APPROVAL:APPROVE_HOD / :APPROVE_GM / :APPROVE_MD.
-- Each is granted to the role whose stage it is. Admin gets all three for testing, but the service
-- still refuses an Admin who created the promotion or who already signed an earlier stage.
-- Role matching is case-insensitive (UI-created roles carry title-case codes). Idempotent.

SELECT setval(pg_get_serial_sequence('auth_operation', 'auth_operation_id'),
    GREATEST(COALESCE((SELECT MAX(auth_operation_id) FROM auth_operation), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_entity', 'entity_id'),
    GREATEST(COALESCE((SELECT MAX(entity_id) FROM auth_entity), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_entity_operation', 'entity_operation_id'),
    GREATEST(COALESCE((SELECT MAX(entity_operation_id) FROM auth_entity_operation), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_role_entity_operation', 'reo_id'),
    GREATEST(COALESCE((SELECT MAX(reo_id) FROM auth_role_entity_operation), 0), 1), true);

INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT v.op_name, true
FROM (VALUES ('APPROVE_HOD'), ('APPROVE_GM'), ('APPROVE_MD')) AS v(op_name)
WHERE NOT EXISTS (SELECT 1 FROM auth_operation o WHERE o.auth_operation_name = v.op_name);

INSERT INTO auth_entity (entity_code, entity_name, is_active, created_date_time)
SELECT 'PROMOTION_APPROVAL', 'Promotion Approval', true, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM auth_entity e WHERE e.entity_code = 'PROMOTION_APPROVAL');

INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active)
SELECT e.entity_id, o.auth_operation_id, true
FROM (VALUES ('APPROVE_HOD'), ('APPROVE_GM'), ('APPROVE_MD')) AS v(op_name)
JOIN auth_entity e ON e.entity_code = 'PROMOTION_APPROVAL'
JOIN LATERAL (SELECT ao.auth_operation_id FROM auth_operation ao
              WHERE ao.auth_operation_name = v.op_name
              ORDER BY ao.auth_operation_id LIMIT 1) o ON true
WHERE NOT EXISTS (SELECT 1 FROM auth_entity_operation eo
                  WHERE eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id);

INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM (VALUES
        ('HOD',   'APPROVE_HOD'),
        ('GM',    'APPROVE_GM'),
        ('MD',    'APPROVE_MD'),
        ('ADMIN', 'APPROVE_HOD'),
        ('ADMIN', 'APPROVE_GM'),
        ('ADMIN', 'APPROVE_MD')
     ) AS p(role_code, op_name)
JOIN auth_role r ON UPPER(r.role_code) = p.role_code
JOIN auth_entity e ON e.entity_code = 'PROMOTION_APPROVAL'
JOIN auth_operation o ON o.auth_operation_name = p.op_name
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;
