-- Biometric machines that connect to us (eSSL / ZKTeco "ADMS" push).
--
--   attendance_devices      gains an approval status, what the machine told us about itself, and a
--                           per-machine switch that decides whether its punches reach attendance
--   device_punch_inbox      every punch exactly as the machine sent it; processed afterwards, so a
--                           processing fault can never lose a punch
--   device_command          commands waiting for a machine to collect (resend punches, reboot, ...)
--   device_heartbeat        a thin trail of contact times, for the online / offline picture
--
-- Existing rows keep working: every machine already registered becomes APPROVED (or ARCHIVED when it
-- was deactivated), and push processing stays OFF until someone turns it on for that machine.

-- ── attendance_devices ─────────────────────────────────────────────────────────────────────────

-- A machine that dials in has no kiosk login, so these two stop being mandatory.
ALTER TABLE attendance_devices
    ALTER COLUMN password_hash DROP NOT NULL,
    ALTER COLUMN pin_hash DROP NOT NULL;

ALTER TABLE attendance_devices
    ADD COLUMN status                  VARCHAR(20)  NOT NULL DEFAULT 'APPROVED',
    ADD COLUMN device_kind             VARCHAR(20)  NOT NULL DEFAULT 'KIOSK',
    ADD COLUMN model                   VARCHAR(100),
    ADD COLUMN firmware                VARCHAR(100),
    ADD COLUMN device_timezone         VARCHAR(60)  NOT NULL DEFAULT 'Asia/Kolkata',
    ADD COLUMN first_seen_at           TIMESTAMP WITH TIME ZONE,
    ADD COLUMN first_seen_ip           VARCHAR(64),
    ADD COLUMN last_seen_at            TIMESTAMP WITH TIME ZONE,
    ADD COLUMN last_seen_ip            VARCHAR(64),
    ADD COLUMN known_ip                VARCHAR(64),
    ADD COLUMN last_punch_at           TIMESTAMP,
    ADD COLUMN clock_drift_seconds     INTEGER,
    ADD COLUMN user_count              INTEGER,
    ADD COLUMN log_count               INTEGER,
    ADD COLUMN approved_by             VARCHAR(100),
    ADD COLUMN approved_at             TIMESTAMP WITH TIME ZONE,
    ADD COLUMN status_reason           VARCHAR(255),
    ADD COLUMN push_processing_enabled BOOLEAN      NOT NULL DEFAULT FALSE,
    ADD COLUMN offline_alerted         BOOLEAN      NOT NULL DEFAULT FALSE;

UPDATE attendance_devices SET device_kind = 'ESSL' WHERE essl_serial IS NOT NULL OR device_no IS NOT NULL;
-- "Deactivated" used to be the closest thing to deleting a machine; its history stays, as ARCHIVED.
UPDATE attendance_devices SET status = 'ARCHIVED' WHERE is_active = FALSE;

ALTER TABLE attendance_devices
    ADD CONSTRAINT chk_attendance_devices_status
        CHECK (status IN ('DISCOVERED', 'APPROVED', 'SUSPENDED', 'REJECTED', 'ARCHIVED')),
    ADD CONSTRAINT chk_attendance_devices_kind CHECK (device_kind IN ('KIOSK', 'ESSL'));

CREATE INDEX idx_attendance_devices_status ON attendance_devices (status);

-- One live record per serial. Skipped (not failed) if the old agent-era data already has a clash;
-- the application then serialises discovery per serial instead.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM attendance_devices
                    WHERE essl_serial IS NOT NULL AND status <> 'ARCHIVED'
                    GROUP BY lower(essl_serial) HAVING count(*) > 1) THEN
        CREATE UNIQUE INDEX uq_attendance_devices_serial
            ON attendance_devices (lower(essl_serial))
            WHERE essl_serial IS NOT NULL AND status <> 'ARCHIVED';
    ELSE
        RAISE NOTICE 'uq_attendance_devices_serial not created: duplicate serials already exist';
    END IF;
END $$;

COMMENT ON COLUMN attendance_devices.status IS 'DISCOVERED (called us, awaiting approval), APPROVED, SUSPENDED (punches held), REJECTED, ARCHIVED (kept for history)';
COMMENT ON COLUMN attendance_devices.device_kind IS 'KIOSK = Android face kiosk, ESSL = fingerprint/face terminal';
COMMENT ON COLUMN attendance_devices.known_ip IS 'Public IP the machine had when approved; a different last_seen_ip raises an alert';
COMMENT ON COLUMN attendance_devices.push_processing_enabled IS 'When false the machine''s punches are stored in device_punch_inbox but not turned into attendance';

-- ── device_punch_inbox ─────────────────────────────────────────────────────────────────────────

CREATE TABLE device_punch_inbox (
    inbox_id          BIGSERIAL PRIMARY KEY,
    device_id         BIGINT       NOT NULL REFERENCES attendance_devices (device_id),
    pin               VARCHAR(50)  NOT NULL,
    device_time       TIMESTAMP    NOT NULL,           -- exactly as the machine wrote it
    punch_time        TIMESTAMP    NOT NULL,           -- converted to the server's time zone
    status_code       VARCHAR(10),
    verify_code       VARCHAR(10),
    work_code         VARCHAR(20),
    raw_line          VARCHAR(500) NOT NULL,
    source_ip         VARCHAR(64),
    received_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    processing_status VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    attempts          INTEGER      NOT NULL DEFAULT 0,
    processed_at      TIMESTAMP WITH TIME ZONE,
    punch_id          BIGINT,
    message           VARCHAR(500),
    CONSTRAINT uq_device_punch_inbox_event UNIQUE (device_id, pin, device_time),
    CONSTRAINT chk_device_punch_inbox_status CHECK (processing_status IN
        ('PENDING', 'PROCESSED', 'DUPLICATE', 'UNMATCHED', 'REVIEW', 'ERROR'))
);

CREATE INDEX idx_device_punch_inbox_pending ON device_punch_inbox (inbox_id) WHERE processing_status = 'PENDING';
CREATE INDEX idx_device_punch_inbox_device  ON device_punch_inbox (device_id, received_at DESC);
CREATE INDEX idx_device_punch_inbox_review  ON device_punch_inbox (processing_status) WHERE processing_status IN ('REVIEW', 'ERROR');

COMMENT ON TABLE device_punch_inbox IS 'Every punch a machine pushed, stored before any payroll logic runs';

-- ── device_command ─────────────────────────────────────────────────────────────────────────────

CREATE TABLE device_command (
    command_id      BIGSERIAL PRIMARY KEY,
    device_id       BIGINT       NOT NULL REFERENCES attendance_devices (device_id),
    command_type    VARCHAR(30)  NOT NULL,
    payload         VARCHAR(500),
    status          VARCHAR(20)  NOT NULL DEFAULT 'QUEUED',
    created_by      VARCHAR(100),
    created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    sent_at         TIMESTAMP WITH TIME ZONE,
    completed_at    TIMESTAMP WITH TIME ZONE,
    result_code     VARCHAR(50),
    result_text     VARCHAR(500),
    CONSTRAINT chk_device_command_status CHECK (status IN ('QUEUED', 'SENT', 'DONE', 'FAILED', 'CANCELLED'))
);

CREATE INDEX idx_device_command_queue  ON device_command (device_id, command_id) WHERE status = 'QUEUED';
CREATE INDEX idx_device_command_device ON device_command (device_id, created_at DESC);

-- ── device_heartbeat ───────────────────────────────────────────────────────────────────────────

CREATE TABLE device_heartbeat (
    heartbeat_id  BIGSERIAL PRIMARY KEY,
    device_id     BIGINT NOT NULL REFERENCES attendance_devices (device_id),
    received_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    source_ip     VARCHAR(64),
    drift_seconds INTEGER
);

CREATE INDEX idx_device_heartbeat_device ON device_heartbeat (device_id, received_at DESC);

-- ── change log: leave out the two high-volume tables ───────────────────────────────────────────

CREATE OR REPLACE FUNCTION sys_attach_change_log()
RETURNS INTEGER LANGUAGE plpgsql AS $$
DECLARE
    -- The log itself, Flyway/Envers bookkeeping, one-time secrets and raw machine logs.
    excluded CONSTANT TEXT[] := ARRAY['sys_change_log', 'flyway_schema_history', 'revinfo',
                                      'auth_otp_token', 'password_reset_tokens', 'auth_password_history',
                                      'attendance_device_logs', 'essl_sync_run_log',
                                      'device_punch_inbox', 'device_heartbeat'];
    t RECORD;
    pk_args TEXT;
    attached INTEGER := 0;
BEGIN
    FOR t IN
        SELECT c.oid, c.relname
          FROM pg_class c
          JOIN pg_namespace n ON n.oid = c.relnamespace
         WHERE n.nspname = current_schema()
           AND c.relkind IN ('r', 'p')
           AND NOT c.relispartition
           AND c.relname <> ALL (excluded)
           AND c.relname !~ '_aud$'
           AND NOT EXISTS (SELECT 1 FROM pg_trigger g WHERE g.tgrelid = c.oid AND g.tgname = 'trg_change_log')
    LOOP
        SELECT string_agg(quote_literal(a.attname), ', ' ORDER BY k.ord)
          INTO pk_args
          FROM pg_index i
          CROSS JOIN LATERAL unnest(i.indkey) WITH ORDINALITY AS k(attnum, ord)
          JOIN pg_attribute a ON a.attrelid = i.indrelid AND a.attnum = k.attnum
         WHERE i.indrelid = t.oid AND i.indisprimary;

        EXECUTE format('CREATE TRIGGER trg_change_log AFTER INSERT OR UPDATE OR DELETE ON %I '
                       'FOR EACH ROW EXECUTE FUNCTION sys_record_change(%s)', t.relname, COALESCE(pk_args, ''));
        EXECUTE format('CREATE TRIGGER trg_change_log_truncate AFTER TRUNCATE ON %I '
                       'FOR EACH STATEMENT EXECUTE FUNCTION sys_record_truncate()', t.relname);
        attached := attached + 1;
    END LOOP;
    RETURN attached;
END $$;


-- ── permissions ────────────────────────────────────────────────────────────────────────────────
-- ATTENDANCE_DEVICE:APPROVE covers approve, reject, suspend, resume, archive, restore and switching a
-- machine's punch processing on or off. Full support logins hold every permission already; the
-- restricted support role gets view only.

SELECT setval(pg_get_serial_sequence('auth_entity_operation', 'entity_operation_id'),
    GREATEST(COALESCE((SELECT MAX(entity_operation_id) FROM auth_entity_operation), 0), 1), true);
SELECT setval(pg_get_serial_sequence('auth_role_entity_operation', 'reo_id'),
    GREATEST(COALESCE((SELECT MAX(reo_id) FROM auth_role_entity_operation), 0), 1), true);

INSERT INTO auth_operation (auth_operation_name, is_active)
SELECT 'APPROVE', true WHERE NOT EXISTS (SELECT 1 FROM auth_operation WHERE auth_operation_name = 'APPROVE');

INSERT INTO auth_entity_operation (entity_id, auth_operation_id, is_active)
SELECT e.entity_id, o.auth_operation_id, true
FROM auth_entity e
JOIN LATERAL (SELECT ao.auth_operation_id FROM auth_operation ao
              WHERE ao.auth_operation_name = 'APPROVE'
              ORDER BY ao.auth_operation_id LIMIT 1) o ON true
WHERE e.entity_code = 'ATTENDANCE_DEVICE'
  AND NOT EXISTS (SELECT 1 FROM auth_entity_operation eo
                  WHERE eo.entity_id = e.entity_id AND eo.auth_operation_id = o.auth_operation_id);

INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role r
JOIN auth_entity e ON e.entity_code = 'ATTENDANCE_DEVICE'
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id
JOIN auth_operation o ON o.auth_operation_id = eo.auth_operation_id AND o.auth_operation_name = 'APPROVE'
WHERE r.role_code = 'SUPER_ADMIN'
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;

INSERT INTO auth_role_entity_operation (role_id, entity_operation_id, created_by, created_date_time)
SELECT r.role_id, eo.entity_operation_id, 'SYSTEM', CURRENT_TIMESTAMP
FROM auth_role r
JOIN auth_entity e ON e.entity_code = 'ATTENDANCE_DEVICE'
JOIN auth_entity_operation eo ON eo.entity_id = e.entity_id
JOIN auth_operation o ON o.auth_operation_id = eo.auth_operation_id AND o.auth_operation_name = 'VIEW'
WHERE r.role_code = 'SUPPORT_RESTRICTED'
ON CONFLICT (role_id, entity_operation_id) DO NOTHING;
