-- =============================================================================
-- V2_066: Add device_no and device_type to attendance_devices
-- =============================================================================
-- Supports eSSL biometric punch machine configuration:
--   • device_no   — numeric eSSL machine ID (e.g. 6, 8, 9, 10, 11, 12, 13, 21)
--   • device_type — IN (In-only), OUT (Out-only), IN_AND_OUT (Both)
-- =============================================================================

ALTER TABLE attendance_devices
    ADD COLUMN IF NOT EXISTS device_no INTEGER,
    ADD COLUMN IF NOT EXISTS device_type VARCHAR(20) DEFAULT 'IN_AND_OUT';

CREATE INDEX IF NOT EXISTS idx_attendance_devices_no
    ON attendance_devices (device_no);

CREATE INDEX IF NOT EXISTS idx_attendance_devices_type
    ON attendance_devices (device_type);

COMMENT ON COLUMN attendance_devices.device_no
    IS 'Numeric eSSL machine ID matching eTimeTrackLite DeviceId (e.g. 6, 8, 9)';
COMMENT ON COLUMN attendance_devices.device_type
    IS 'Punch direction enforcement: IN (In only), OUT (Out only), IN_AND_OUT (Bi-directional)';
