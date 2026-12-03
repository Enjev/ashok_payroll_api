-- V2_171 - Permissions for Payroll Documents (Reports > Payroll Documents): bank NEFT and transfer
-- statements, ESI upload, PF ECR upload and the PF & ESI abstract.
--
-- One new entity, REPORT_PAYROLL_DOCS, with VIEW_ALL and EXPORT. SUPER_ADMIN and every role that
-- holds the matching operation on the Salary Report receives it; anyone else is granted it from the
-- role matrix. These files carry bank account numbers. Idempotent.

SELECT setval(pg_get_serial_sequence('auth_entity_operation', 'entity_operation_id'),
    GREATEST(COALESCE((SELECT MAX(entity_operation_id) FROM auth_entity_operation), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_role_entity_operation', 'reo_id'),
    GREATEST(COALESCE((SELECT MAX(reo_id) FROM auth_role_entity_operation), 0), 1), true);

INSERT INTO auth_entity (entity_code, entity_name, is_active, created_date_time)
SELECT 'REPORT_PAYROLL_DOCS', 'Payroll Documents', true, CURRENT_TIMESTAMP
WHERE NOT EXISTS (SELECT 1 FROM auth_entity WHERE entity_code = 'REPORT_PAYROLL_DOCS');

INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active)
SELECT e.entity_id, o.auth_operation_id, true
FROM auth_entity e
JOIN (VALUES ('VIEW_ALL'), ('EXPORT')) AS p(op_name) ON true
JOIN LATERAL (SELECT ao.auth_operation_id FROM auth_operation ao
              WHERE ao.auth_operation_name = p.op_name
              ORDER BY ao.auth_operation_id LIMIT 1) o ON true
WHERE e.entity_code = 'REPORT_PAYROLL_DOCS'
  AND NOT EXISTS (SELECT 1 FROM auth_entity_operation eo
                  WHERE eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id);

-- SUPER_ADMIN: both operations.
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role r
JOIN auth_entity e ON e.entity_code = 'REPORT_PAYROLL_DOCS'
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id
WHERE r.role_code = 'SUPER_ADMIN'
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- Roles that hold the same operation on the Salary Report get it on Payroll Documents.
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT DISTINCT src.role_id, dst.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role_entity_operation src
JOIN auth_entity_operation seo ON seo.entity_operation_id = src.entity_operation_id
JOIN auth_entity se ON se.entity_id = seo.entity_id AND se.entity_code = 'REPORT_SALARY'
JOIN auth_operation so ON so.auth_operation_id = seo.auth_operation_id
JOIN auth_entity de ON de.entity_code = 'REPORT_PAYROLL_DOCS'
JOIN auth_operation dop ON dop.auth_operation_name = so.auth_operation_name
JOIN auth_entity_operation dst ON dst.entity_id = de.entity_id AND dst.auth_operation_id = dop.auth_operation_id
WHERE so.auth_operation_name IN ('VIEW_ALL', 'EXPORT')
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;
