-- V2_058: Add eSSL device serial number to attendance_devices
-- This allows mapping the eSSL biometric device's serial number to an internal device record

ALTER TABLE attendance_devices
    ADD COLUMN IF NOT EXISTS essl_serial VARCHAR(100);

CREATE INDEX IF NOT EXISTS idx_attendance_devices_essl_serial
    ON attendance_devices (essl_serial);

COMMENT ON COLUMN attendance_devices.essl_serial IS 'eSSL biometric device serial number (used for sync agent mapping)';
