-- =========================================================================================
-- ADD ATTENDANCE DEVICE MANAGEMENT TABLES
-- Migration: V2_023__add_attendance_device_management.sql
-- Purpose: Support kiosk/device-based face recognition attendance with device registration,
--          PIN security, audit logging, and face-recognition punch metadata.
-- =========================================================================================

-- =========================================================================
-- 1. ATTENDANCE_DEVICES: Registered kiosk/biometric devices
-- =========================================================================
CREATE TABLE IF NOT EXISTS attendance_devices (
    device_id           BIGSERIAL PRIMARY KEY,
    device_name         VARCHAR(100) NOT NULL,
    location_id         VARCHAR(50),
    device_username     VARCHAR(100) NOT NULL UNIQUE,
    password_hash       VARCHAR(255) NOT NULL,
    pin_hash            VARCHAR(255) NOT NULL,
    android_device_id   VARCHAR(255),
    is_active           BOOLEAN NOT NULL DEFAULT TRUE,
    branch_id           INTEGER REFERENCES master_branch(branch_id),
    last_login_at       TIMESTAMP WITH TIME ZONE,
    created_by          VARCHAR(100),
    created_date_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by          VARCHAR(100),
    updated_date_time   TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_attendance_devices_username ON attendance_devices(device_username);
CREATE INDEX IF NOT EXISTS idx_attendance_devices_branch ON attendance_devices(branch_id);
CREATE INDEX IF NOT EXISTS idx_attendance_devices_active ON attendance_devices(is_active);
CREATE INDEX IF NOT EXISTS idx_attendance_devices_android ON attendance_devices(android_device_id);

COMMENT ON TABLE attendance_devices IS 'Registered attendance kiosk/biometric devices';
COMMENT ON COLUMN attendance_devices.device_username IS 'Unique login username for the device';
COMMENT ON COLUMN attendance_devices.pin_hash IS 'BCrypt-hashed 6-digit PIN for kiosk exit';
COMMENT ON COLUMN attendance_devices.android_device_id IS 'Auto-bound Android hardware ID on first login';

-- =========================================================================
-- 2. ATTENDANCE_DEVICE_LOGS: Audit trail for device events
-- =========================================================================
CREATE TABLE IF NOT EXISTS attendance_device_logs (
    log_id              BIGSERIAL PRIMARY KEY,
    device_id           BIGINT NOT NULL REFERENCES attendance_devices(device_id) ON DELETE CASCADE,
    event_type          VARCHAR(50) NOT NULL,
    event_data          JSONB,
    created_date_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_device_logs_device ON attendance_device_logs(device_id);
CREATE INDEX IF NOT EXISTS idx_device_logs_event_type ON attendance_device_logs(event_type);
CREATE INDEX IF NOT EXISTS idx_device_logs_created ON attendance_device_logs(created_date_time DESC);

COMMENT ON TABLE attendance_device_logs IS 'Audit log for device events (LOGIN, PUNCH, SYNC, ERROR)';
COMMENT ON COLUMN attendance_device_logs.event_type IS 'Event type: LOGIN, PUNCH, SYNC, ERROR, PIN_ATTEMPT';
COMMENT ON COLUMN attendance_device_logs.event_data IS 'Flexible JSON payload for event-specific data';

-- =========================================================================
-- 3. EXTEND emp_attend_raw_punch: Add face recognition metadata
-- =========================================================================
ALTER TABLE emp_attend_raw_punch
    ADD COLUMN IF NOT EXISTS face_match_confidence NUMERIC(5,4);

ALTER TABLE emp_attend_raw_punch
    ADD COLUMN IF NOT EXISTS face_device_id VARCHAR(100);

ALTER TABLE emp_attend_raw_punch
    ADD COLUMN IF NOT EXISTS punch_source VARCHAR(20) DEFAULT 'MANUAL';

COMMENT ON COLUMN emp_attend_raw_punch.face_match_confidence IS 'Face match confidence score (0.0000-1.0000) from facial recognition';
COMMENT ON COLUMN emp_attend_raw_punch.face_device_id IS 'Device username of the face recognition kiosk';
COMMENT ON COLUMN emp_attend_raw_punch.punch_source IS 'Source of punch: MANUAL (admin entry), FACE (facial recognition), DEVICE (biometric device)';

CREATE INDEX IF NOT EXISTS idx_punch_source ON emp_attend_raw_punch(punch_source);
CREATE INDEX IF NOT EXISTS idx_punch_face_device ON emp_attend_raw_punch(face_device_id);

-- =========================================================================
-- 4. RBAC PERMISSIONS: ATTENDANCE_DEVICE entity with CRUD operations
-- =========================================================================

-- Step 4a: Add ATTENDANCE_DEVICE entity
INSERT INTO auth_entity (entity_code, entity_name, is_active, created_date_time, created_by)
VALUES ('ATTENDANCE_DEVICE', 'Attendance Device Management', true, CURRENT_TIMESTAMP, 'SYSTEM')
ON CONFLICT (entity_code) DO NOTHING;

-- Step 4b: Ensure required operations exist
INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT 'VIEW', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'VIEW')
UNION ALL
SELECT 'CREATE', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'CREATE')
UNION ALL
SELECT 'UPDATE', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'UPDATE')
UNION ALL
SELECT 'DELETE', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'DELETE');

-- Step 4c: Create Entity-Operation mappings for ATTENDANCE_DEVICE
INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active, created_date_time, created_by)
SELECT
    e.entity_id,
    o.auth_operation_id,
    true,
    CURRENT_TIMESTAMP,
    'SYSTEM'
FROM auth_entity e
CROSS JOIN auth_operation o
WHERE e.entity_code = 'ATTENDANCE_DEVICE'
  AND o.auth_operation_name IN ('VIEW', 'CREATE', 'UPDATE', 'DELETE')
  AND NOT EXISTS (
      SELECT 1 FROM auth_entity_operation aeo
      WHERE aeo.entity_id = e.entity_id AND aeo.auth_operation_id = o.auth_operation_id
  );

-- Step 4d: Grant ALL ATTENDANCE_DEVICE permissions to SUPER_ADMIN and HR_ADMIN
INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_date_time, created_by)
SELECT
    r.role_id,
    eo.entity_operation_id,
    CURRENT_TIMESTAMP,
    'SYSTEM'
FROM auth_role r
CROSS JOIN auth_entity_operation eo
JOIN auth_entity e ON eo.entity_id = e.entity_id
JOIN auth_operation o ON eo.auth_operation_id = o.auth_operation_id
WHERE r.role_code IN ('SUPER_ADMIN', 'HR_ADMIN')
  AND e.entity_code = 'ATTENDANCE_DEVICE'
  AND o.auth_operation_name IN ('VIEW', 'CREATE', 'UPDATE', 'DELETE')
  AND r.is_active = true
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;
