-- V2_118 — Normalize the misspelled SUPERVISOR role code and re-grant Work Management.
--
-- On staging the supervisor role was created through the Roles UI with
-- role_code = 'SUPERVISIOR' (extra "I"); prod carries the same role as
-- 'Supervisor' (title case, like all prod UI-created roles). The display name
-- still reads "Supervisor", so the Role Permissions matrix looked correct,
-- but V2_116 and V2_117 join on role_code = 'SUPERVISOR' and therefore
-- granted nothing on either database (verified on ashok_payroll_staging_v2:
-- 0 grants for the role after both migrations ran successfully).
--
-- All supervisor matching below is CASE-INSENSITIVE so the grants land on
-- whichever spelling a database carries ('Supervisor' on prod and on staging
-- after the role sync, 'SUPERVISOR' elsewhere).
--
-- STEP 1 normalizes the code: plain rename when the correct spelling is
-- absent (the staging case; all child tables FK on role_id so they are
-- unaffected), or merge-then-drop when both spellings exist.
-- STEP 2 re-runs the V2_116 / V2_117 grants (idempotent, ON CONFLICT DO NOTHING).

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 1a: rename the typo to the prod-canonical spelling when no
--          correctly-spelled supervisor role exists yet
-- ─────────────────────────────────────────────────────────────────────────────
UPDATE auth_role
SET role_code = 'Supervisor',
    updated_by = 'SYSTEM',
    updated_date_time = CURRENT_TIMESTAMP
WHERE role_code = 'SUPERVISIOR'
  AND NOT EXISTS (SELECT 1 FROM auth_role r2 WHERE UPPER(r2.role_code) = 'SUPERVISOR');

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 1b: merge path (only effective when both spellings exist)
-- ─────────────────────────────────────────────────────────────────────────────

-- 1b.1 copy entity-operation grants that the good role does not have yet
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT good.role_id, bad_reo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role good
JOIN auth_role bad ON bad.role_code = 'SUPERVISIOR'
JOIN auth_role_entity_operation bad_reo ON bad_reo.role_id = bad.role_id
WHERE UPPER(good.role_code) = 'SUPERVISOR' AND good.role_code <> 'SUPERVISIOR'
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

DELETE FROM auth_role_entity_operation reo
USING auth_role bad, auth_role good
WHERE reo.role_id = bad.role_id
  AND bad.role_code = 'SUPERVISIOR'
  AND good.role_id <> bad.role_id
  AND UPPER(good.role_code) = 'SUPERVISOR';

-- 1b.2 copy user-role assignments (minimal column list + NOT EXISTS guard:
--      some environments carry a bare auth_user_role(user_id, role_id) with no
--      audit columns and no unique constraint for ON CONFLICT)
INSERT INTO auth_user_role (user_id, role_id)
SELECT ur.user_id, good.role_id
FROM auth_user_role ur
JOIN auth_role bad ON bad.role_id = ur.role_id AND bad.role_code = 'SUPERVISIOR'
JOIN auth_role good ON UPPER(good.role_code) = 'SUPERVISOR' AND good.role_code <> 'SUPERVISIOR'
WHERE NOT EXISTS (SELECT 1 FROM auth_user_role x
                  WHERE x.user_id = ur.user_id AND x.role_id = good.role_id);

DELETE FROM auth_user_role ur
USING auth_role bad, auth_role good
WHERE ur.role_id = bad.role_id
  AND bad.role_code = 'SUPERVISIOR'
  AND good.role_id <> bad.role_id
  AND UPPER(good.role_code) = 'SUPERVISOR';

-- 1b.3 copy legacy permission grants (same bare-table caveat as 1b.2)
INSERT INTO auth_role_permission (role_id, perm_id)
SELECT good.role_id, rp.perm_id
FROM auth_role_permission rp
JOIN auth_role bad ON bad.role_id = rp.role_id AND bad.role_code = 'SUPERVISIOR'
JOIN auth_role good ON UPPER(good.role_code) = 'SUPERVISOR' AND good.role_code <> 'SUPERVISIOR'
WHERE NOT EXISTS (SELECT 1 FROM auth_role_permission x
                  WHERE x.role_id = good.role_id AND x.perm_id = rp.perm_id);

DELETE FROM auth_role_permission rp
USING auth_role bad, auth_role good
WHERE rp.role_id = bad.role_id
  AND bad.role_code = 'SUPERVISIOR'
  AND good.role_id <> bad.role_id
  AND UPPER(good.role_code) = 'SUPERVISOR';

-- 1b.4 drop the typo role once fully drained. auth_access_role / admin_user_role
--      also FK auth_role (one with ON DELETE RESTRICT) but do not exist in every
--      environment, so their checks are guarded with to_regclass inside a DO block.
DO $$
DECLARE
    refs bigint;
    chk  bigint;
BEGIN
    SELECT COUNT(*) INTO refs
    FROM auth_role_entity_operation r JOIN auth_role b ON b.role_id = r.role_id
    WHERE b.role_code = 'SUPERVISIOR';
    SELECT COUNT(*) INTO chk
    FROM auth_user_role r JOIN auth_role b ON b.role_id = r.role_id
    WHERE b.role_code = 'SUPERVISIOR';
    refs := refs + chk;
    SELECT COUNT(*) INTO chk
    FROM auth_role_permission r JOIN auth_role b ON b.role_id = r.role_id
    WHERE b.role_code = 'SUPERVISIOR';
    refs := refs + chk;
    IF to_regclass('public.auth_access_role') IS NOT NULL THEN
        EXECUTE 'SELECT COUNT(*) FROM auth_access_role r JOIN auth_role b ON b.role_id = r.role_id WHERE b.role_code = ''SUPERVISIOR''' INTO chk;
        refs := refs + chk;
    END IF;
    IF to_regclass('public.admin_user_role') IS NOT NULL THEN
        EXECUTE 'SELECT COUNT(*) FROM admin_user_role r JOIN auth_role b ON b.role_id = r.role_id WHERE b.role_code = ''SUPERVISIOR''' INTO chk;
        refs := refs + chk;
    END IF;
    IF refs = 0 THEN
        DELETE FROM auth_role
        WHERE role_code = 'SUPERVISIOR'
          AND EXISTS (SELECT 1 FROM auth_role g WHERE UPPER(g.role_code) = 'SUPERVISOR' AND g.role_code <> 'SUPERVISIOR');
    END IF;
END $$;

-- ─────────────────────────────────────────────────────────────────────────────
-- STEP 2: re-run the Work Management grants (V2_116 + V2_117), idempotent
-- ─────────────────────────────────────────────────────────────────────────────

-- 2a. the supervisor role (any spelling) gets every catalogued
--     MACHINE_ASSIGNMENT pair (V2_116, case-insensitive re-run)
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role r
JOIN auth_entity e ON e.entity_code = 'MACHINE_ASSIGNMENT'
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id
WHERE UPPER(r.role_code) = 'SUPERVISOR'
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- 2b. SUPER_ADMIN / HR_ADMIN get both WORK_MANAGEMENT view pairs (V2_117 4a)
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role r
JOIN auth_entity e ON e.entity_code = 'WORK_MANAGEMENT'
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id
WHERE r.role_code IN ('SUPER_ADMIN', 'HR_ADMIN')
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

-- 2c. mirror: every role holding MACHINE_ASSIGNMENT:VIEW_ALL (now including the
--     renamed supervisor role) gets WORK_MANAGEMENT:VIEW_ALL (V2_117 4b)
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT DISTINCT src.role_id, wm.eo_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM (
    SELECT reo.role_id
    FROM auth_role_entity_operation reo
    JOIN auth_entity_operation eo ON eo.entity_operation_id = reo.entity_operation_id
    JOIN auth_entity e ON e.entity_id = eo.entity_id AND e.entity_code = 'MACHINE_ASSIGNMENT'
    JOIN auth_operation o ON o.auth_operation_id = eo.auth_operation_id
                         AND o.auth_operation_name = 'VIEW_ALL'
) src
CROSS JOIN LATERAL (
    SELECT eo2.entity_operation_id AS eo_id
    FROM auth_entity e2
    JOIN auth_entity_operation eo2 ON eo2.entity_id = e2.entity_id
    JOIN auth_operation o2 ON o2.auth_operation_id = eo2.auth_operation_id
                          AND o2.auth_operation_name = 'VIEW_ALL'
    WHERE e2.entity_code = 'WORK_MANAGEMENT'
    ORDER BY eo2.entity_operation_id
    LIMIT 1
) wm
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;
