-- V2_089 — Introduce PERFORMANCE_LOG:ADMIN.
--
-- Update/delete of a performance log previously treated EMPLOYEE:VIEW_ALL as an admin
-- override. That is a read grant held by every HR viewer, so anyone who could see the
-- employee directory could edit or delete another manager's disciplinary record — the
-- ownership check in PerformanceLogService was unreachable in practice.
--
-- This adds a dedicated authority and grants it only to SUPER_ADMIN and HR_ADMIN.
-- Managers keep authoring and editing their own logs via the ownership check.

INSERT INTO auth_permission (perm_code, perm_group, description) VALUES
    ('PERFORMANCE_LOG:ADMIN', 'EMPLOYEE',
     'Edit or delete performance logs authored by another manager')
ON CONFLICT (perm_code) DO NOTHING;

INSERT INTO auth_role_permission (role_id, perm_id)
SELECT r.role_id, p.perm_id
FROM auth_role r
CROSS JOIN auth_permission p
WHERE r.role_code IN ('SUPER_ADMIN', 'HR_ADMIN')
  AND p.perm_code = 'PERFORMANCE_LOG:ADMIN'
ON CONFLICT DO NOTHING;
