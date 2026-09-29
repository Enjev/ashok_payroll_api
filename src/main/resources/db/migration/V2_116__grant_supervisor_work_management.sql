-- V2_116 — Grant the Work Management section to the SUPERVISOR role.
--
-- "Work Management" (SideNav section; routes /attendance/work-management and
-- /work-management) is the Machine Assignment page, gated by
-- MACHINE_ASSIGNMENT:VIEW_ALL. V2_114 seeded the MACHINE_ASSIGNMENT catalog
-- (VIEW_ALL, CREATE, UPDATE, DELETE, EXPORT) but granted it only to
-- SUPER_ADMIN, HR_ADMIN and the self-service EMPLOYEE pairs, so supervisors
-- could not open the section they supervise.
--
-- SUPERVISOR is created through the Roles UI (no seed migration inserts it),
-- so the grant joins on role_code and is a no-op on databases where the role
-- does not exist. Every catalogued MACHINE_ASSIGNMENT pair is granted;
-- ON CONFLICT keeps re-runs and matrix-edited rows safe.

INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role r
JOIN auth_entity e ON e.entity_code = 'MACHINE_ASSIGNMENT'
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id
WHERE r.role_code = 'SUPERVISOR'
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;
