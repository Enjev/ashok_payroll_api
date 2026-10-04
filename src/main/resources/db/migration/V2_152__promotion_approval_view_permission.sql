-- V2_152 - A view permission for the promotion approvals page.
--
-- The page rule is that an action permission alone never opens a page, so the approvers (HOD, GM, MD)
-- need a view permission as well as their stage permission. PROMOTION_APPROVAL:VIEW_ALL opens the
-- Promotion Approvals page; the stage permissions (V2_146) still decide who can approve or reject at
-- each stage. Idempotent.

SELECT setval(pg_get_serial_sequence('auth_entity_operation', 'entity_operation_id'),
    GREATEST(COALESCE((SELECT MAX(entity_operation_id) FROM auth_entity_operation), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_role_entity_operation', 'reo_id'),
    GREATEST(COALESCE((SELECT MAX(reo_id) FROM auth_role_entity_operation), 0), 1), true);

INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active)
SELECT e.entity_id, o.auth_operation_id, true
FROM auth_entity e
JOIN LATERAL (SELECT ao.auth_operation_id FROM auth_operation ao
              WHERE ao.auth_operation_name = 'VIEW_ALL'
              ORDER BY ao.auth_operation_id LIMIT 1) o ON true
WHERE e.entity_code = 'PROMOTION_APPROVAL'
  AND NOT EXISTS (SELECT 1 FROM auth_entity_operation eo
                  WHERE eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id);

INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM (VALUES ('HOD'), ('GM'), ('MD'), ('ADMIN')) AS p(role_code)
JOIN auth_role r ON UPPER(r.role_code) = p.role_code
JOIN auth_entity e ON e.entity_code = 'PROMOTION_APPROVAL'
JOIN auth_operation o ON o.auth_operation_name = 'VIEW_ALL'
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;
