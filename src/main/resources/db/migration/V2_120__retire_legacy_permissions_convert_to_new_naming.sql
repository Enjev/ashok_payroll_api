-- V2_120 — Retire the legacy auth_permission system and convert what is still live
-- into the entity x operation ("new naming") catalogue.
--
-- Background: two permission systems coexisted. The legacy auth_permission /
-- auth_role_permission tables still carried old-style perm_codes (VIEW_EMPLOYEE_ALL,
-- MANAGE_USERS, ...) plus a few new-style codes stored in the wrong table
-- (WORKER_PROMOTION:VIEW, WORK_MANAGEMENT:VIEW_OWN, ...). Those rows are handed out
-- as authorities by UserManagementService.getUserPermissions, so they silently grant
-- backend access behind the Role Permissions matrix's back, and old-style codes leak
-- into login payloads even though no UI gate matches them any more.
--
-- This migration:
--   STEP 1  drops the empty title-case 'Attendance' entity shell (duplicate of ATTENDANCE).
--   STEP 2-4 add the fine-grained operations/entities the UI now gates on:
--            EMPLOYEE:VIEW_DETAIL / PASSWORD_UPDATE / TWO_FA_UPDATE / LOGIN_ACCESS,
--            PAYROLL_RUN:APPROVE, LEAVE:ADMIN,
--            USER_MANAGEMENT:VIEW_ALL/ADMIN and ROLE_MANAGEMENT:VIEW_ALL/ADMIN
--            (the user/role administration endpoints previously enforced the legacy
--            VIEW_USERS / MANAGE_USERS / MANAGE_ROLES codes).
--   STEP 5  ports legacy grants into the catalogue:
--            5a/5b legacy rows whose perm_code is already ENTITY:OPERATION form are
--                copied to the matching catalogue pair;
--            5c  the three legacy codes still enforced by @PreAuthorize are mapped to
--                their new-naming equivalents (VIEW_USERS -> USER_MANAGEMENT:VIEW_ALL,
--                MANAGE_USERS -> USER_MANAGEMENT:ADMIN,
--                MANAGE_ROLES -> ROLE_MANAGEMENT:ADMIN + VIEW_ALL);
--            5d  every remaining legacy grant row and perm_code row is deleted — the
--                old-style codes match no gate and no controller any more.
--   STEP 6  seeds the new employee operations to the roles that hold the coarse
--            permission today (view scopes -> VIEW_DETAIL, EMPLOYEE:UPDATE -> the three
--            account operations) so behaviour is unchanged until admins re-toggle.
-- All steps are idempotent (NOT EXISTS guards); role joins are by role_id so the
-- title-case UI-created role codes need no matching here.

-- STEP 0: resync serial sequences (defensive; mirrors V2_114 STEP 0b)
SELECT setval(pg_get_serial_sequence('auth_entity', 'entity_id'),
    GREATEST(COALESCE((SELECT MAX(entity_id) FROM auth_entity), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_operation', 'auth_operation_id'),
    GREATEST(COALESCE((SELECT MAX(auth_operation_id) FROM auth_operation), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_entity_operation', 'entity_operation_id'),
    GREATEST(COALESCE((SELECT MAX(entity_operation_id) FROM auth_entity_operation), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_role_entity_operation', 'reo_id'),
    GREATEST(COALESCE((SELECT MAX(reo_id) FROM auth_role_entity_operation), 0), 1), true);

-- STEP 1: drop the empty old-naming 'Attendance' entity shell (ATTENDANCE is the real one)
DELETE FROM auth_entity e
WHERE e.entity_code = 'Attendance'
  AND NOT EXISTS (SELECT 1 FROM auth_entity_operation eo WHERE eo.entity_id = e.entity_id);

-- STEP 2: new operations
INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT v.op_name, true
FROM (VALUES ('VIEW_DETAIL'), ('PASSWORD_UPDATE'), ('TWO_FA_UPDATE'), ('LOGIN_ACCESS')) v(op_name)
WHERE NOT EXISTS (SELECT 1 FROM auth_operation o WHERE o.auth_operation_name = v.op_name);

-- STEP 3: new entities for user / role administration
INSERT INTO auth_entity (entity_code, entity_name, is_active)
SELECT v.code, v.name, true
FROM (VALUES ('USER_MANAGEMENT', 'User Management'), ('ROLE_MANAGEMENT', 'Role Management')) v(code, name)
WHERE NOT EXISTS (SELECT 1 FROM auth_entity e WHERE e.entity_code = v.code);

-- STEP 4: catalogue pairs for the new and mapped permissions
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active)
SELECT e.entity_id, o.auth_operation_id, true
FROM (VALUES
        ('EMPLOYEE', 'VIEW_DETAIL'),
        ('EMPLOYEE', 'PASSWORD_UPDATE'),
        ('EMPLOYEE', 'TWO_FA_UPDATE'),
        ('EMPLOYEE', 'LOGIN_ACCESS'),
        ('PAYROLL_RUN', 'APPROVE'),
        ('LEAVE', 'ADMIN'),
        ('USER_MANAGEMENT', 'VIEW_ALL'),
        ('USER_MANAGEMENT', 'ADMIN'),
        ('ROLE_MANAGEMENT', 'VIEW_ALL'),
        ('ROLE_MANAGEMENT', 'ADMIN')
     ) v(entity_code, op_name)
JOIN auth_entity e ON e.entity_code = v.entity_code
JOIN LATERAL (SELECT ao.auth_operation_id FROM auth_operation ao
              WHERE ao.auth_operation_name = v.op_name
              ORDER BY ao.auth_operation_id LIMIT 1) o ON true
WHERE NOT EXISTS (SELECT 1 FROM auth_entity_operation eo
                  WHERE eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id);

-- STEP 5a: ensure catalogue pairs exist for legacy rows already stored in ENTITY:OPERATION form
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active)
SELECT e.entity_id, o.auth_operation_id, true
FROM (SELECT DISTINCT split_part(p.perm_code, ':', 1) AS entity_code,
                      split_part(p.perm_code, ':', 2) AS op_name
      FROM auth_permission p WHERE p.perm_code LIKE '%:%') v
JOIN auth_entity e ON e.entity_code = v.entity_code
JOIN LATERAL (SELECT ao.auth_operation_id FROM auth_operation ao
              WHERE ao.auth_operation_name = v.op_name
              ORDER BY ao.auth_operation_id LIMIT 1) o ON true
WHERE NOT EXISTS (SELECT 1 FROM auth_entity_operation eo
                  WHERE eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id);

-- STEP 5b: port those grants to the catalogue pair (lowest pair id wins where duplicates exist)
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id)
SELECT rp.role_id, leo.entity_operation_id
FROM auth_role_permission rp
JOIN auth_permission p ON p.perm_id = rp.perm_id
CROSS JOIN LATERAL (
    SELECT eo.entity_operation_id
    FROM auth_entity_operation eo
    JOIN auth_entity e ON e.entity_id = eo.entity_id
    JOIN auth_operation o ON o.auth_operation_id = eo.auth_operation_id
    WHERE e.entity_code = split_part(p.perm_code, ':', 1)
      AND o.auth_operation_name = split_part(p.perm_code, ':', 2)
    ORDER BY eo.entity_operation_id LIMIT 1
) leo
WHERE p.perm_code LIKE '%:%'
  AND NOT EXISTS (SELECT 1 FROM auth_role_entity_operation x
                  WHERE x.role_id = rp.role_id AND x.entity_operation_id = leo.entity_operation_id);

-- STEP 5c: port the legacy codes still enforced by @PreAuthorize to their new-naming pairs
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id)
SELECT rp.role_id, leo.entity_operation_id
FROM auth_role_permission rp
JOIN auth_permission p ON p.perm_id = rp.perm_id
JOIN (VALUES
        ('VIEW_USERS', 'USER_MANAGEMENT', 'VIEW_ALL'),
        ('MANAGE_USERS', 'USER_MANAGEMENT', 'ADMIN'),
        ('MANAGE_ROLES', 'ROLE_MANAGEMENT', 'ADMIN'),
        ('MANAGE_ROLES', 'ROLE_MANAGEMENT', 'VIEW_ALL')
     ) m(perm_code, entity_code, op_name) ON m.perm_code = p.perm_code
CROSS JOIN LATERAL (
    SELECT eo.entity_operation_id
    FROM auth_entity_operation eo
    JOIN auth_entity e ON e.entity_id = eo.entity_id
    JOIN auth_operation o ON o.auth_operation_id = eo.auth_operation_id
    WHERE e.entity_code = m.entity_code AND o.auth_operation_name = m.op_name
    ORDER BY eo.entity_operation_id LIMIT 1
) leo
WHERE NOT EXISTS (SELECT 1 FROM auth_role_entity_operation x
                  WHERE x.role_id = rp.role_id AND x.entity_operation_id = leo.entity_operation_id);

-- STEP 5d: retire the legacy system — every grant and perm_code row is now ported or dead
DELETE FROM auth_role_permission;
DELETE FROM auth_permission;

-- STEP 6: seed the fine-grained employee operations from today's coarse holders
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id)
SELECT src.role_id, tgt.entity_operation_id
FROM (SELECT DISTINCT reo.role_id
      FROM auth_role_entity_operation reo
      JOIN auth_entity_operation eo ON eo.entity_operation_id = reo.entity_operation_id
      JOIN auth_entity e ON e.entity_id = eo.entity_id
      JOIN auth_operation o ON o.auth_operation_id = eo.auth_operation_id
      WHERE e.entity_code = 'EMPLOYEE'
        AND o.auth_operation_name IN ('VIEW_ALL', 'VIEW_BRANCHWISE', 'VIEW_DIVISIONWISE',
                                      'VIEW_DEPARTMENTWISE', 'VIEW_OWN')) src
CROSS JOIN (SELECT eo.entity_operation_id FROM auth_entity_operation eo
            JOIN auth_entity e ON e.entity_id = eo.entity_id
            JOIN auth_operation o ON o.auth_operation_id = eo.auth_operation_id
            WHERE e.entity_code = 'EMPLOYEE' AND o.auth_operation_name = 'VIEW_DETAIL'
            ORDER BY eo.entity_operation_id LIMIT 1) tgt
WHERE NOT EXISTS (SELECT 1 FROM auth_role_entity_operation x
                  WHERE x.role_id = src.role_id AND x.entity_operation_id = tgt.entity_operation_id);

INSERT INTO auth_role_entity_operation (role_id, entity_operation_id)
SELECT src.role_id, tgt.entity_operation_id
FROM (SELECT DISTINCT reo.role_id
      FROM auth_role_entity_operation reo
      JOIN auth_entity_operation eo ON eo.entity_operation_id = reo.entity_operation_id
      JOIN auth_entity e ON e.entity_id = eo.entity_id
      JOIN auth_operation o ON o.auth_operation_id = eo.auth_operation_id
      WHERE e.entity_code = 'EMPLOYEE' AND o.auth_operation_name = 'UPDATE') src
CROSS JOIN (SELECT v.op_name, leo.entity_operation_id
            FROM (VALUES ('PASSWORD_UPDATE'), ('TWO_FA_UPDATE'), ('LOGIN_ACCESS')) v(op_name)
            CROSS JOIN LATERAL (SELECT eo.entity_operation_id FROM auth_entity_operation eo
                                JOIN auth_entity e ON e.entity_id = eo.entity_id
                                JOIN auth_operation o ON o.auth_operation_id = eo.auth_operation_id
                                WHERE e.entity_code = 'EMPLOYEE' AND o.auth_operation_name = v.op_name
                                ORDER BY eo.entity_operation_id LIMIT 1) leo) tgt
WHERE NOT EXISTS (SELECT 1 FROM auth_role_entity_operation x
                  WHERE x.role_id = src.role_id AND x.entity_operation_id = tgt.entity_operation_id);

-- STEP 7: revoke user/role administration from the Worker role. The legacy matrix had
-- left MANAGE_USERS / MANAGE_ROLES on Worker; STEP 5c ports them faithfully so they
-- become visible here, but a worker account must never administer users or roles.
DELETE FROM auth_role_entity_operation reo
USING auth_role r, auth_entity_operation eo, auth_entity e
WHERE reo.role_id = r.role_id
  AND reo.entity_operation_id = eo.entity_operation_id
  AND eo.entity_id = e.entity_id
  AND UPPER(r.role_code) = 'WORKER'
  AND e.entity_code IN ('USER_MANAGEMENT', 'ROLE_MANAGEMENT');
