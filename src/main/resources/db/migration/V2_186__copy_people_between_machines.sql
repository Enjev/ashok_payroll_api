-- Copying a whole person (name, card, password, admin level and every fingerprint) from one
-- biometric machine to others.
--
--   device_user.password   the password a machine reports for a person, kept so it can be copied.
--                          device_user is already left out of the app-wide change log, and the
--                          password is never sent to the browser.
--   device_person_copy     one person to copy from one machine to another. It waits while the
--                          source machine sends the person's fingerprints, then the person and every
--                          finger are queued for the target machine.

ALTER TABLE device_user ADD COLUMN IF NOT EXISTS password VARCHAR(20);

CREATE TABLE IF NOT EXISTS device_person_copy (
    copy_id            BIGSERIAL PRIMARY KEY,
    source_device_id   BIGINT       NOT NULL REFERENCES attendance_devices (device_id),
    target_device_id   BIGINT       NOT NULL REFERENCES attendance_devices (device_id),
    pin                VARCHAR(50)  NOT NULL,
    copy_admin         BOOLEAN      NOT NULL DEFAULT TRUE,
    status             VARCHAR(20)  NOT NULL DEFAULT 'WAITING',
    fingerprints_sent  INTEGER,
    problem            VARCHAR(300),
    created_by         VARCHAR(100),
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    released_at        TIMESTAMP WITH TIME ZONE
);

CREATE INDEX IF NOT EXISTS idx_device_person_copy_target_status ON device_person_copy (target_device_id, status);
CREATE INDEX IF NOT EXISTS idx_device_person_copy_source ON device_person_copy (source_device_id, created_at DESC);
