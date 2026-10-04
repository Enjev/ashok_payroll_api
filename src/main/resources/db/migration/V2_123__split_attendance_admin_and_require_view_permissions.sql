-- V2_123 — Retire ATTENDANCE:ADMIN, and make a VIEW permission mandatory for every page.
--
-- Two rules drive this migration (see the permission review of 29 Sep 2026):
--
--   1. ATTENDANCE:ADMIN was a master key on 15+ endpoints/pages. It is removed and split into
--      per-page operations:
--        ATTENDANCE_REGISTER   VIEW_ALL (everyone) / VIEW_TEAM (reporting hierarchy) / UPDATE (reprocess, manual entry)
--        ATTENDANCE_CORRECTION VIEW_ALL / UPDATE (edit) / APPROVE (approve, reject, revert)   [new entity]
--        MONTHLY_SUMMARY       VIEW_ALL / CREATE (consolidate) / UPDATE (finalize, unfinalize)
--        ATTENDANCE            APPLY (punch) / UPDATE / DELETE (punch edit/delete) / IMPORT
--        MANUAL_PUNCH          VIEW / CREATE / APPROVE
--        UNREGISTERED_PUNCH    VIEW_ALL / UPDATE
--        MACHINE_ASSIGNMENT    VIEW_ALL / CREATE / UPDATE / DELETE
--        SHIFT                 ASSIGN
--
--   2. A page opens only with its VIEW permission. Add/update/approve permissions no longer open a
--      page by themselves. To keep every role working, each role that holds an action operation
--      but no view operation on that entity is granted the matching view:
--        * management roles (any EMPLOYEE scope view)  -> VIEW_ALL for management ops
--        * self-service roles / self-service ops       -> VIEW_OWN (or VIEW) so nothing widens
--        * approvers (LEAVE/OVERTIME/ON_DUTY/EXIT_PROCESS/MANUAL_PUNCH/EMPLOYEE :APPROVE) open their
--          inbox with the employee view, so they get EMPLOYEE:VIEW_OWN when they hold no employee view.
--
-- Legacy alternates that the old routes/APIs accepted (DASHBOARD:VIEW_ALL for a report, etc.) are
-- converted into the page's own view permission so nobody loses a page they reach today.
--
-- Idempotent: NOT EXISTS / ON CONFLICT throughout.

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 0: resync sequences (same guard as V2_114 / V2_121)
-- ─────────────────────────────────────────────────────────────────────────────
SELECT setval(pg_get_serial_sequence('auth_operation', 'auth_operation_id'),
    GREATEST(COALESCE((SELECT MAX(auth_operation_id) FROM auth_operation), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_entity', 'entity_id'),
    GREATEST(COALESCE((SELECT MAX(entity_id) FROM auth_entity), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_entity_operation', 'entity_operation_id'),
    GREATEST(COALESCE((SELECT MAX(entity_operation_id) FROM auth_entity_operation), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_role_entity_operation', 'reo_id'),
    GREATEST(COALESCE((SELECT MAX(reo_id) FROM auth_role_entity_operation), 0), 1), true);

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 1: operations
-- ─────────────────────────────────────────────────────────────────────────────
INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT v.op_name, true
FROM (VALUES ('VIEW_TEAM'), ('WITHDRAW')) AS v(op_name)
WHERE NOT EXISTS (SELECT 1 FROM auth_operation o WHERE o.auth_operation_name = v.op_name);

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 2: entities
-- ─────────────────────────────────────────────────────────────────────────────
INSERT INTO auth_entity (entity_code, entity_name, is_active, created_date_time)
SELECT v.entity_code, v.entity_name, true, CURRENT_TIMESTAMP
FROM (VALUES ('ATTENDANCE_CORRECTION', 'Attendance Correction')) AS v(entity_code, entity_name)
WHERE NOT EXISTS (SELECT 1 FROM auth_entity e WHERE e.entity_code = v.entity_code);

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 3: catalogue pairs
-- ─────────────────────────────────────────────────────────────────────────────
CREATE TEMP TABLE tmp_new_pair (entity_code VARCHAR(100), op_name VARCHAR(100)) ON COMMIT DROP;
INSERT INTO tmp_new_pair (entity_code, op_name) VALUES
('ATTENDANCE', 'APPLY'), ('ATTENDANCE', 'UPDATE'), ('ATTENDANCE', 'DELETE'),
('ATTENDANCE_REGISTER', 'VIEW_TEAM'), ('ATTENDANCE_REGISTER', 'UPDATE'),
('ATTENDANCE_CORRECTION', 'VIEW_ALL'), ('ATTENDANCE_CORRECTION', 'UPDATE'), ('ATTENDANCE_CORRECTION', 'APPROVE'),
('MONTHLY_SUMMARY', 'CREATE'), ('MONTHLY_SUMMARY', 'UPDATE'),
('LEAVE', 'WITHDRAW'), ('LEAVE', 'VIEW_TEAM'),
('OVERTIME', 'WITHDRAW'), ('ON_DUTY', 'WITHDRAW'),
('PAYSLIP', 'CREATE'),
('POI', 'APPROVE');

INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active)
SELECT e.entity_id, o.auth_operation_id, true
FROM tmp_new_pair t
JOIN auth_entity e ON e.entity_code = t.entity_code
JOIN LATERAL (SELECT ao.auth_operation_id FROM auth_operation ao
              WHERE ao.auth_operation_name = t.op_name
              ORDER BY ao.auth_operation_id LIMIT 1) o ON true
WHERE NOT EXISTS (SELECT 1 FROM auth_entity_operation eo
                  WHERE eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id);

SELECT setval(pg_get_serial_sequence('auth_entity_operation', 'entity_operation_id'),
    GREATEST(COALESCE((SELECT MAX(entity_operation_id) FROM auth_entity_operation), 0), 1), true);

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 4: snapshots (taken before any grant changes)
-- ─────────────────────────────────────────────────────────────────────────────
CREATE TEMP TABLE tmp_catalog ON COMMIT DROP AS
SELECT eo.entity_operation_id, e.entity_code, o.auth_operation_name AS op_name
FROM auth_entity_operation eo
JOIN auth_entity e ON e.entity_id = eo.entity_id
JOIN auth_operation o ON o.auth_operation_id = eo.auth_operation_id
WHERE COALESCE(eo.is_active, true) = true;

CREATE TEMP TABLE tmp_role_perm ON COMMIT DROP AS
SELECT reo.role_id, c.entity_code, c.op_name
FROM auth_role_entity_operation reo
JOIN tmp_catalog c ON c.entity_operation_id = reo.entity_operation_id;

-- Management role = holds an employee-wide (or scoped) view. Everything else is self-service.
CREATE TEMP TABLE tmp_mgmt_role ON COMMIT DROP AS
SELECT DISTINCT role_id FROM tmp_role_perm
WHERE entity_code = 'EMPLOYEE'
  AND op_name IN ('VIEW_ALL', 'VIEW_BRANCHWISE', 'VIEW_DIVISIONWISE', 'VIEW_DEPARTMENTWISE');

CREATE TEMP TABLE tmp_grant (role_id INT NOT NULL, entity_code VARCHAR(100) NOT NULL, op_name VARCHAR(100) NOT NULL)
ON COMMIT DROP;

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 5a: ATTENDANCE:ADMIN holders receive the split permissions
-- ─────────────────────────────────────────────────────────────────────────────
INSERT INTO tmp_grant (role_id, entity_code, op_name)
SELECT r.role_id, m.entity_code, m.op_name
FROM (SELECT DISTINCT role_id FROM tmp_role_perm WHERE entity_code = 'ATTENDANCE' AND op_name = 'ADMIN') r
CROSS JOIN (VALUES
    ('ATTENDANCE_REGISTER', 'VIEW_ALL'), ('ATTENDANCE_REGISTER', 'UPDATE'), ('ATTENDANCE_REGISTER', 'EXPORT'),
    ('ATTENDANCE', 'APPLY'), ('ATTENDANCE', 'UPDATE'), ('ATTENDANCE', 'DELETE'), ('ATTENDANCE', 'IMPORT'),
    ('ATTENDANCE_CORRECTION', 'VIEW_ALL'), ('ATTENDANCE_CORRECTION', 'UPDATE'), ('ATTENDANCE_CORRECTION', 'APPROVE'),
    ('MONTHLY_SUMMARY', 'VIEW_ALL'), ('MONTHLY_SUMMARY', 'CREATE'), ('MONTHLY_SUMMARY', 'UPDATE'),
    ('MANUAL_PUNCH', 'VIEW'), ('MANUAL_PUNCH', 'CREATE'), ('MANUAL_PUNCH', 'APPROVE'),
    ('UNREGISTERED_PUNCH', 'VIEW_ALL'), ('UNREGISTERED_PUNCH', 'UPDATE'),
    ('MACHINE_ASSIGNMENT', 'VIEW_ALL'), ('MACHINE_ASSIGNMENT', 'CREATE'),
    ('MACHINE_ASSIGNMENT', 'UPDATE'), ('MACHINE_ASSIGNMENT', 'DELETE'),
    ('SHIFT', 'ASSIGN')
) AS m(entity_code, op_name);

-- Register: roles that reached it through ATTENDANCE_REGISTER:VIEW_ALL without ADMIN only ever saw
-- their reporting hierarchy (or themselves) -> they become VIEW_TEAM and lose the everyone scope.
CREATE TEMP TABLE tmp_register_team_role ON COMMIT DROP AS
SELECT DISTINCT p.role_id FROM tmp_role_perm p
WHERE p.entity_code = 'ATTENDANCE_REGISTER' AND p.op_name = 'VIEW_ALL'
  AND NOT EXISTS (SELECT 1 FROM tmp_role_perm a
                  WHERE a.role_id = p.role_id AND a.entity_code = 'ATTENDANCE' AND a.op_name = 'ADMIN');

INSERT INTO tmp_grant (role_id, entity_code, op_name)
SELECT role_id, 'ATTENDANCE_REGISTER', 'VIEW_TEAM' FROM tmp_register_team_role;

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 5b: alternates the old routes/APIs accepted -> the page's own view permission
-- ─────────────────────────────────────────────────────────────────────────────
INSERT INTO tmp_grant (role_id, entity_code, op_name)
SELECT DISTINCT p.role_id, a.target_entity, a.target_op
FROM (VALUES
    ('PERFORMANCE_DASHBOARD', 'VIEW_ALL', 'DASHBOARD', 'VIEW_ALL'),
    ('REPORT_WORK_VALIDATION', 'VIEW_ALL', 'ATTENDANCE', 'VIEW_ALL'),
    ('REPORT_WORK_VALIDATION', 'VIEW_ALL', 'DASHBOARD', 'VIEW_ALL'),
    ('REPORT_WORK_VALIDATION', 'VIEW_ALL', 'HR_OVERVIEW', 'VIEW_ALL'),
    ('REPORT_AUTOMATIC', 'VIEW_ALL', 'ATTENDANCE', 'VIEW_ALL'),
    ('REPORT_AUTOMATIC', 'VIEW_ALL', 'DASHBOARD', 'VIEW_ALL'),
    ('REPORT_AUTOMATIC', 'VIEW_ALL', 'HR_OVERVIEW', 'VIEW_ALL'),
    ('REPORT_ABSENTEEISM', 'VIEW_ALL', 'ATTENDANCE', 'VIEW_ALL'),
    ('REPORT_ABSENTEEISM', 'VIEW_ALL', 'DASHBOARD', 'VIEW_ALL'),
    ('REPORT_ABSENTEEISM', 'VIEW_ALL', 'HR_OVERVIEW', 'VIEW_ALL'),
    ('REPORT_MANUAL_ATTENDANCE', 'VIEW_ALL', 'ATTENDANCE', 'VIEW_ALL'),
    ('REPORT_MANUAL_ATTENDANCE', 'VIEW_ALL', 'DASHBOARD', 'VIEW_ALL'),
    ('REPORT_MANUAL_ATTENDANCE', 'VIEW_ALL', 'HR_OVERVIEW', 'VIEW_ALL'),
    ('REPORT_CURRENT_SALARY', 'VIEW_ALL', 'SALARY', 'VIEW_ALL'),
    ('REPORT_CURRENT_SALARY', 'VIEW_ALL', 'ATTENDANCE', 'VIEW_ALL'),
    ('REPORT_CURRENT_SALARY', 'VIEW_ALL', 'DASHBOARD', 'VIEW_ALL'),
    ('REPORT_CURRENT_SALARY', 'VIEW_ALL', 'HR_OVERVIEW', 'VIEW_ALL'),
    ('REPORT_ALLOWANCE_DEDUCTION', 'VIEW_ALL', 'ALLOWANCE_DEDUCTION', 'VIEW_ALL'),
    ('REPORT_ALLOWANCE_DEDUCTION', 'VIEW_ALL', 'SALARY', 'VIEW_ALL'),
    ('REPORT_ALLOWANCE_DEDUCTION', 'VIEW_ALL', 'ATTENDANCE', 'VIEW_ALL'),
    ('REPORT_ALLOWANCE_DEDUCTION', 'VIEW_ALL', 'DASHBOARD', 'VIEW_ALL'),
    ('REPORT_ALLOWANCE_DEDUCTION', 'VIEW_ALL', 'HR_OVERVIEW', 'VIEW_ALL'),
    ('UNREGISTERED_PUNCH', 'VIEW_ALL', 'ATTENDANCE', 'VIEW_ALL'),
    ('UNREGISTERED_PUNCH', 'VIEW_ALL', 'ATTENDANCE_DEVICE', 'VIEW'),
    ('UNREGISTERED_PUNCH', 'VIEW_ALL', 'WEBSITE_SETTINGS', 'VIEW_ALL'),
    ('HELPER', 'VIEW_ALL', 'EMPLOYEE', 'VIEW_ALL'),
    ('WORKER_PROMOTION', 'VIEW_ALL', 'WORKER_PROMOTION', 'VIEW'),
    ('OVERTIME_REPORT', 'VIEW_ALL', 'OVERTIME', 'VIEW_ALL'),
    ('OVERTIME_PAYMENT', 'VIEW_ALL', 'OVERTIME', 'VIEW_ALL'),
    ('OVERTIME_PAYMENT', 'VIEW_ALL', 'OVERTIME', 'APPROVE'),
    ('OVERTIME_PAYMENT', 'VIEW_ALL', 'SALARY_ASSIGNMENT', 'VIEW_ALL'),
    ('LEAVE_REPORT', 'VIEW_ALL', 'LEAVE', 'VIEW_ALL'),
    ('EARNED_LEAVE', 'VIEW_ALL', 'LEAVE', 'VIEW_ALL'),
    ('SHIFT_ROSTER', 'VIEW_ALL', 'SHIFT', 'VIEW_ALL'),
    ('SHIFT', 'VIEW_ALL', 'SHIFT', 'ASSIGN'),
    ('SHIFT', 'VIEW_ALL', 'SHIFT', 'CREATE'),
    ('PAYSLIP', 'CREATE', 'PAYSLIP', 'VIEW_ALL'),
    ('EXIT_PROCESS', 'APPROVE', 'EMPLOYEE', 'APPROVE'),
    ('EARNED_LEAVE', 'UPDATE', 'LEAVE', 'APPROVE'),
    ('EARNED_LEAVE', 'UPDATE', 'LEAVE_TYPE', 'UPDATE'),
    ('EARNED_LEAVE', 'UPDATE', 'LEAVE_TYPE', 'CREATE'),
    ('SALARY_ABSTRACT', 'VIEW_ALL', 'PAYSLIP', 'VIEW_ALL'),
    ('SALARY_ABSTRACT', 'VIEW_ALL', 'PAYROLL_RUN', 'CREATE'),
    ('GRADE_ASSIGNMENT', 'VIEW_ALL', 'EMPLOYEE', 'VIEW_ALL'),
    ('GRADE_ASSIGNMENT', 'CREATE', 'EMPLOYEE', 'CREATE'),
    ('GRADE_ASSIGNMENT', 'UPDATE', 'EMPLOYEE', 'UPDATE'),
    ('WORKER_PROMOTION', 'VIEW_ALL', 'EMPLOYEE', 'VIEW_ALL'),
    ('PERFORMANCE_LOG', 'VIEW_ALL', 'EMPLOYEE', 'VIEW_ALL'),
    ('PERFORMANCE_LOG', 'CREATE', 'EMPLOYEE', 'CREATE'),
    ('PERFORMANCE_LOG', 'CREATE', 'EMPLOYEE', 'UPDATE'),
    ('PERFORMANCE_LOG', 'UPDATE', 'EMPLOYEE', 'UPDATE'),
    ('PERFORMANCE_LOG', 'DELETE', 'EMPLOYEE', 'DELETE')
) AS a(target_entity, target_op, source_entity, source_op)
JOIN tmp_role_perm p ON p.entity_code = a.source_entity AND p.op_name = a.source_op;

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 5c: approvers open their inbox with the employee view
-- ─────────────────────────────────────────────────────────────────────────────
INSERT INTO tmp_grant (role_id, entity_code, op_name)
SELECT DISTINCT p.role_id, 'EMPLOYEE', 'VIEW_OWN'
FROM tmp_role_perm p
WHERE p.op_name = 'APPROVE'
  AND p.entity_code IN ('LEAVE', 'OVERTIME', 'ON_DUTY', 'EXIT_PROCESS', 'MANUAL_PUNCH', 'EMPLOYEE')
  AND NOT EXISTS (SELECT 1 FROM tmp_role_perm v
                  WHERE v.role_id = p.role_id AND v.entity_code = 'EMPLOYEE'
                    AND v.op_name IN ('VIEW_ALL', 'VIEW_BRANCHWISE', 'VIEW_DIVISIONWISE',
                                      'VIEW_DEPARTMENTWISE', 'VIEW_OWN'));

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 5d: every action operation implies the entity's view
-- ─────────────────────────────────────────────────────────────────────────────
CREATE TEMP TABLE tmp_all_perm ON COMMIT DROP AS
SELECT role_id, entity_code, op_name FROM tmp_role_perm
UNION
SELECT role_id, entity_code, op_name FROM tmp_grant;

INSERT INTO tmp_grant (role_id, entity_code, op_name)
SELECT DISTINCT ON (l.role_id, l.entity_code) l.role_id, l.entity_code, c.op_name
FROM (
    SELECT DISTINCT w.role_id, w.entity_code,
           (w.op_name IN ('APPLY', 'WITHDRAW', 'UPDATE_OWN', 'UPLOAD', 'EXPORT')
            OR NOT EXISTS (SELECT 1 FROM tmp_mgmt_role m WHERE m.role_id = w.role_id)) AS narrow,
           EXISTS (SELECT 1 FROM tmp_mgmt_role m WHERE m.role_id = w.role_id) AS is_mgmt
    FROM tmp_all_perm w
    WHERE w.op_name IN ('CREATE', 'UPDATE', 'DELETE', 'APPROVE', 'REVIEW', 'IMPORT', 'UPLOAD', 'EXPORT', 'ASSIGN',
                        'APPLY', 'WITHDRAW', 'UPDATE_OWN', 'APPROVE_HOD', 'APPROVE_GM', 'APPROVE_MD')
      AND NOT (w.op_name = 'APPROVE'
               AND w.entity_code IN ('LEAVE', 'OVERTIME', 'ON_DUTY', 'EXIT_PROCESS', 'MANUAL_PUNCH', 'EMPLOYEE'))
      AND NOT EXISTS (SELECT 1 FROM tmp_all_perm v
                      WHERE v.role_id = w.role_id AND v.entity_code = w.entity_code
                        AND v.op_name IN ('VIEW', 'VIEW_ALL', 'VIEW_OWN', 'VIEW_TEAM',
                                          'VIEW_BRANCHWISE', 'VIEW_DIVISIONWISE', 'VIEW_DEPARTMENTWISE'))
) l
JOIN tmp_catalog c ON c.entity_code = l.entity_code
                  AND c.op_name IN ('VIEW_ALL', 'VIEW_OWN', 'VIEW')
-- A self-service role is never widened to a company-wide view: when the entity has no VIEW_OWN/VIEW
-- (e.g. POI) it is left without one rather than given VIEW_ALL. Review those in the role matrix.
WHERE NOT (l.narrow AND NOT l.is_mgmt AND c.op_name = 'VIEW_ALL')
ORDER BY l.role_id, l.entity_code,
         CASE WHEN l.narrow THEN CASE c.op_name WHEN 'VIEW_OWN' THEN 1 WHEN 'VIEW' THEN 2 ELSE 3 END
              ELSE CASE c.op_name WHEN 'VIEW_ALL' THEN 1 WHEN 'VIEW' THEN 2 ELSE 3 END END;

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 6: apply
-- ─────────────────────────────────────────────────────────────────────────────
-- Register VIEW_ALL -> VIEW_TEAM swap for the non-admin roles found in 5a.
DELETE FROM auth_role_entity_operation reo
USING tmp_catalog c, tmp_register_team_role t
WHERE reo.entity_operation_id = c.entity_operation_id
  AND c.entity_code = 'ATTENDANCE_REGISTER' AND c.op_name = 'VIEW_ALL'
  AND reo.role_id = t.role_id;

INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT DISTINCT g.role_id, c.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM tmp_grant g
JOIN tmp_catalog c ON c.entity_code = g.entity_code AND c.op_name = g.op_name
WHERE NOT (g.entity_code = 'ATTENDANCE_REGISTER' AND g.op_name = 'VIEW_ALL'
           AND g.role_id IN (SELECT role_id FROM tmp_register_team_role))
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- Roles that lost the register everyone-scope in the swap but were ADMIN-derived are unaffected
-- (tmp_register_team_role excludes ADMIN holders).

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 7: remove ATTENDANCE:ADMIN
-- ─────────────────────────────────────────────────────────────────────────────
DELETE FROM auth_role_entity_operation
WHERE entity_operation_id IN (SELECT entity_operation_id FROM tmp_catalog
                              WHERE entity_code = 'ATTENDANCE' AND op_name = 'ADMIN');

DELETE FROM auth_entity_operation
WHERE entity_operation_id IN (SELECT entity_operation_id FROM tmp_catalog
                              WHERE entity_code = 'ATTENDANCE' AND op_name = 'ADMIN');
