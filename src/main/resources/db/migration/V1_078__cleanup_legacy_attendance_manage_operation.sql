-- =========================================================================================
-- CLEANUP LEGACY ATTENDANCE ENTITY-OPERATION MAPPING
-- Migration: V1_078__cleanup_legacy_attendance_manage_operation.sql
-- Removes the old MANAGE operation mapping from the ATTENDANCE entity,
-- which is replaced by the ADMIN operation added in V1_076.
-- =========================================================================================

-- Step 1: Remove role assignments for the ATTENDANCE:MANAGE entity-operation
DELETE FROM auth_role_entity_operation
WHERE entity_operation_id IN (
    SELECT eo.entity_operation_id
    FROM auth_entity_operation eo
    JOIN auth_entity e ON eo.entity_id = e.entity_id
    JOIN auth_operation o ON eo.auth_operation_id = o.auth_operation_id
    WHERE e.entity_code = 'ATTENDANCE'
      AND o.auth_operation_name = 'MANAGE'
);

-- Step 2: Remove the ATTENDANCE:MANAGE entity-operation mapping itself
DELETE FROM auth_entity_operation
WHERE entity_id = (SELECT entity_id FROM auth_entity WHERE entity_code = 'ATTENDANCE')
  AND auth_operation_id = (SELECT auth_operation_id FROM auth_operation WHERE auth_operation_name = 'MANAGE');
