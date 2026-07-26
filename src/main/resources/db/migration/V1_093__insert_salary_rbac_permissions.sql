-- Salary module RBAC: operations, entities, entity-operation mappings, role grants.
-- Follows V1_076 pattern (auth_entity, WHERE NOT EXISTS for entity_operation).

INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT 'APPROVE', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'APPROVE')
UNION ALL
SELECT 'SUBMIT', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'SUBMIT')
UNION ALL
SELECT 'GENERATE', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'GENERATE')
UNION ALL
SELECT 'PUBLISH', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'PUBLISH')
UNION ALL
SELECT 'EXPORT', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'EXPORT')
UNION ALL
SELECT 'VERIFY', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'VERIFY')
UNION ALL
SELECT 'CLOSE', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'CLOSE')
UNION ALL
SELECT 'EDIT', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'EDIT')
UNION ALL
SELECT 'UPLOAD', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'UPLOAD');

INSERT INTO auth_entity (entity_code, entity_name, is_active, created_date_time)
VALUES
('SALARY_ASSIGNMENT', 'Salary Assignment', true, CURRENT_TIMESTAMP),
('SALARY_REVISION', 'Salary Revision', true, CURRENT_TIMESTAMP),
('SALARY_ADJUSTMENT', 'Incentive & Deduction', true, CURRENT_TIMESTAMP),
('LOAN', 'Loans & Advances', true, CURRENT_TIMESTAMP),
('PAYSLIP', 'Payslips', true, CURRENT_TIMESTAMP),
('IT_DECLARATION', 'IT Declaration', true, CURRENT_TIMESTAMP),
('POI', 'Proof of Investment', true, CURRENT_TIMESTAMP),
('IT_STATEMENT', 'IT Statement', true, CURRENT_TIMESTAMP),
('YTD_REPORT', 'YTD Report', true, CURRENT_TIMESTAMP)
ON CONFLICT (entity_code) DO NOTHING;

-- Map entity ↔ operations (idempotent)
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP, 'SYSTEM'
FROM auth_entity e
JOIN auth_operation o ON o.auth_operation_name IN ('VIEW_OWN', 'VIEW_ALL', 'CREATE', 'EDIT', 'APPROVE')
WHERE e.entity_code = 'SALARY_ASSIGNMENT'
  AND NOT EXISTS (
      SELECT 1 FROM auth_entity_operation aeo
      WHERE aeo.entity_id = e.entity_id AND aeo.auth_operation_id = o.auth_operation_id);

INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP, 'SYSTEM'
FROM auth_entity e
JOIN auth_operation o ON o.auth_operation_name IN ('VIEW_OWN', 'VIEW_ALL', 'CREATE', 'EDIT', 'APPROVE', 'DELETE')
WHERE e.entity_code = 'SALARY_REVISION'
  AND NOT EXISTS (
      SELECT 1 FROM auth_entity_operation aeo
      WHERE aeo.entity_id = e.entity_id AND aeo.auth_operation_id = o.auth_operation_id);

INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP, 'SYSTEM'
FROM auth_entity e
JOIN auth_operation o ON o.auth_operation_name IN ('VIEW_OWN', 'VIEW_ALL', 'CREATE', 'EDIT', 'DELETE')
WHERE e.entity_code = 'SALARY_ADJUSTMENT'
  AND NOT EXISTS (
      SELECT 1 FROM auth_entity_operation aeo
      WHERE aeo.entity_id = e.entity_id AND aeo.auth_operation_id = o.auth_operation_id);

INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP, 'SYSTEM'
FROM auth_entity e
JOIN auth_operation o ON o.auth_operation_name IN ('VIEW_OWN', 'VIEW_ALL', 'CREATE', 'EDIT', 'CLOSE')
WHERE e.entity_code = 'LOAN'
  AND NOT EXISTS (
      SELECT 1 FROM auth_entity_operation aeo
      WHERE aeo.entity_id = e.entity_id AND aeo.auth_operation_id = o.auth_operation_id);

INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP, 'SYSTEM'
FROM auth_entity e
JOIN auth_operation o ON o.auth_operation_name IN ('VIEW_OWN', 'VIEW_ALL', 'GENERATE', 'PUBLISH')
WHERE e.entity_code = 'PAYSLIP'
  AND NOT EXISTS (
      SELECT 1 FROM auth_entity_operation aeo
      WHERE aeo.entity_id = e.entity_id AND aeo.auth_operation_id = o.auth_operation_id);

INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP, 'SYSTEM'
FROM auth_entity e
JOIN auth_operation o ON o.auth_operation_name IN ('VIEW_OWN', 'VIEW_ALL', 'SUBMIT', 'APPROVE')
WHERE e.entity_code = 'IT_DECLARATION'
  AND NOT EXISTS (
      SELECT 1 FROM auth_entity_operation aeo
      WHERE aeo.entity_id = e.entity_id AND aeo.auth_operation_id = o.auth_operation_id);

INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP, 'SYSTEM'
FROM auth_entity e
JOIN auth_operation o ON o.auth_operation_name IN ('VIEW_OWN', 'VIEW_ALL', 'UPLOAD', 'VERIFY')
WHERE e.entity_code = 'POI'
  AND NOT EXISTS (
      SELECT 1 FROM auth_entity_operation aeo
      WHERE aeo.entity_id = e.entity_id AND aeo.auth_operation_id = o.auth_operation_id);

INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT e.entity_id, o.auth_operation_id, true, CURRENT_TIMESTAMP, 'SYSTEM'
FROM auth_entity e
JOIN auth_operation o ON o.auth_operation_name IN ('VIEW_OWN', 'VIEW_ALL', 'EXPORT')
WHERE e.entity_code IN ('IT_STATEMENT', 'YTD_REPORT')
  AND NOT EXISTS (
      SELECT 1 FROM auth_entity_operation aeo
      WHERE aeo.entity_id = e.entity_id AND aeo.auth_operation_id = o.auth_operation_id);

-- Role grants (per SALARY_IMPLEMENTATION.md §7.3) + SUPER_ADMIN = full set

-- EMPLOYEE
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time)
SELECT r.role_id, eo.entity_operation_id, CURRENT_TIMESTAMP
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
JOIN auth_operation o ON eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code = 'EMPLOYEE'
  AND (
    (e.entity_code = 'SALARY_ASSIGNMENT' AND o.auth_operation_name = 'VIEW_OWN')
    OR (e.entity_code = 'SALARY_REVISION' AND o.auth_operation_name = 'VIEW_OWN')
    OR (e.entity_code = 'LOAN' AND o.auth_operation_name = 'VIEW_OWN')
    OR (e.entity_code = 'PAYSLIP' AND o.auth_operation_name = 'VIEW_OWN')
    OR (e.entity_code = 'IT_DECLARATION' AND o.auth_operation_name IN ('VIEW_OWN', 'SUBMIT'))
    OR (e.entity_code = 'POI' AND o.auth_operation_name IN ('VIEW_OWN', 'UPLOAD'))
    OR (e.entity_code = 'IT_STATEMENT' AND o.auth_operation_name = 'VIEW_OWN')
    OR (e.entity_code = 'YTD_REPORT' AND o.auth_operation_name IN ('VIEW_OWN', 'EXPORT'))
  )
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- HR_ADMIN
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time)
SELECT r.role_id, eo.entity_operation_id, CURRENT_TIMESTAMP
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
JOIN auth_operation o ON eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code = 'HR_ADMIN'
  AND (
    (e.entity_code = 'SALARY_ASSIGNMENT' AND o.auth_operation_name IN ('VIEW_ALL', 'CREATE', 'EDIT', 'APPROVE'))
    OR (e.entity_code = 'SALARY_REVISION' AND o.auth_operation_name IN ('VIEW_ALL', 'CREATE', 'EDIT', 'APPROVE', 'DELETE'))
    OR (e.entity_code = 'SALARY_ADJUSTMENT' AND o.auth_operation_name IN ('VIEW_ALL', 'CREATE', 'EDIT', 'DELETE'))
    OR (e.entity_code = 'LOAN' AND o.auth_operation_name IN ('VIEW_ALL', 'CREATE', 'EDIT', 'CLOSE'))
    OR (e.entity_code = 'PAYSLIP' AND o.auth_operation_name IN ('VIEW_ALL', 'PUBLISH'))
    OR (e.entity_code = 'IT_DECLARATION' AND o.auth_operation_name IN ('VIEW_ALL', 'APPROVE'))
    OR (e.entity_code = 'POI' AND o.auth_operation_name IN ('VIEW_ALL', 'VERIFY'))
    OR (e.entity_code = 'IT_STATEMENT' AND o.auth_operation_name IN ('VIEW_ALL', 'EXPORT'))
    OR (e.entity_code = 'YTD_REPORT' AND o.auth_operation_name IN ('VIEW_ALL', 'EXPORT'))
  )
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- PAYROLL_ADMIN
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time)
SELECT r.role_id, eo.entity_operation_id, CURRENT_TIMESTAMP
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
JOIN auth_operation o ON eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code = 'PAYROLL_ADMIN'
  AND (
    (e.entity_code = 'SALARY_ASSIGNMENT' AND o.auth_operation_name IN ('VIEW_ALL', 'CREATE', 'EDIT', 'APPROVE'))
    OR (e.entity_code = 'SALARY_REVISION' AND o.auth_operation_name IN ('VIEW_ALL', 'CREATE', 'APPROVE'))
    OR (e.entity_code = 'SALARY_ADJUSTMENT' AND o.auth_operation_name IN ('VIEW_ALL', 'CREATE', 'EDIT', 'DELETE'))
    OR (e.entity_code = 'LOAN' AND o.auth_operation_name IN ('VIEW_ALL', 'CREATE', 'EDIT', 'CLOSE'))
    OR (e.entity_code = 'PAYSLIP' AND o.auth_operation_name IN ('VIEW_ALL', 'GENERATE', 'PUBLISH'))
    OR (e.entity_code = 'IT_DECLARATION' AND o.auth_operation_name IN ('VIEW_ALL', 'APPROVE'))
    OR (e.entity_code = 'POI' AND o.auth_operation_name IN ('VIEW_ALL', 'VERIFY'))
    OR (e.entity_code = 'IT_STATEMENT' AND o.auth_operation_name IN ('VIEW_ALL', 'EXPORT'))
    OR (e.entity_code = 'YTD_REPORT' AND o.auth_operation_name IN ('VIEW_ALL', 'EXPORT'))
  )
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- FINANCE_MANAGER
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time)
SELECT r.role_id, eo.entity_operation_id, CURRENT_TIMESTAMP
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
JOIN auth_operation o ON eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code = 'FINANCE_MANAGER'
  AND (
    (e.entity_code = 'SALARY_ASSIGNMENT' AND o.auth_operation_name = 'VIEW_ALL')
    OR (e.entity_code = 'SALARY_REVISION' AND o.auth_operation_name = 'VIEW_ALL')
    OR (e.entity_code = 'SALARY_ADJUSTMENT' AND o.auth_operation_name = 'VIEW_ALL')
    OR (e.entity_code = 'LOAN' AND o.auth_operation_name = 'VIEW_ALL')
    OR (e.entity_code = 'PAYSLIP' AND o.auth_operation_name = 'VIEW_ALL')
    OR (e.entity_code = 'IT_STATEMENT' AND o.auth_operation_name IN ('VIEW_ALL', 'EXPORT'))
    OR (e.entity_code = 'YTD_REPORT' AND o.auth_operation_name IN ('VIEW_ALL', 'EXPORT'))
  )
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- SUPER_ADMIN: all salary module operations
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time)
SELECT r.role_id, eo.entity_operation_id, CURRENT_TIMESTAMP
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
WHERE r.role_code = 'SUPER_ADMIN'
  AND e.entity_code IN (
    'SALARY_ASSIGNMENT', 'SALARY_REVISION', 'SALARY_ADJUSTMENT', 'LOAN',
    'PAYSLIP', 'IT_DECLARATION', 'POI', 'IT_STATEMENT', 'YTD_REPORT'
  )
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;
