-- Who is enrolled on each biometric machine, and the fingerprint templates read from them.
--
--   device_user          the people a machine reports (machine ID = employee number), refreshed when
--                        an administrator asks the machine for its list, and kept in step when we add
--                        or remove someone through the machine control page
--   device_fingerprint   fingerprint templates read from a machine, kept so they can be copied to
--                        other machines. Never sent to the browser.
--
-- device_command.payload can now name a stored fingerprint ("fp:<id>:<pin>:<finger>") rather than
-- carry the template itself, so the payload column is unchanged.

CREATE TABLE IF NOT EXISTS device_user (
    device_user_id  BIGSERIAL PRIMARY KEY,
    device_id       BIGINT       NOT NULL REFERENCES attendance_devices (device_id),
    pin             VARCHAR(50)  NOT NULL,
    name            VARCHAR(100),
    privilege       INTEGER,
    card            VARCHAR(30),
    has_password    BOOLEAN      NOT NULL DEFAULT FALSE,
    source          VARCHAR(20)  NOT NULL DEFAULT 'MACHINE',
    last_seen_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_device_user UNIQUE (device_id, pin)
);

CREATE TABLE IF NOT EXISTS device_fingerprint (
    fingerprint_id        BIGSERIAL PRIMARY KEY,
    device_id             BIGINT       NOT NULL REFERENCES attendance_devices (device_id),
    pin                   VARCHAR(50)  NOT NULL,
    finger_index          INTEGER      NOT NULL,
    template              TEXT         NOT NULL,
    template_size         INTEGER,
    valid_flag            INTEGER,
    template_format       VARCHAR(10)  NOT NULL DEFAULT 'FP',
    major_ver             VARCHAR(10),
    minor_ver             VARCHAR(10),
    copied_from_device_id BIGINT,
    received_at           TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_device_fingerprint UNIQUE (device_id, pin, finger_index)
);

CREATE INDEX IF NOT EXISTS idx_device_fingerprint_device_pin ON device_fingerprint (device_id, pin);

-- ── change log: biometric templates must not be copied into the app-wide change log ─────────────

CREATE OR REPLACE FUNCTION sys_attach_change_log()
RETURNS INTEGER LANGUAGE plpgsql AS $$
DECLARE
    -- The log itself, Flyway/Envers bookkeeping, one-time secrets, raw machine logs and biometric data.
    excluded CONSTANT TEXT[] := ARRAY['sys_change_log', 'flyway_schema_history', 'revinfo',
                                      'auth_otp_token', 'password_reset_tokens', 'auth_password_history',
                                      'attendance_device_logs', 'essl_sync_run_log',
                                      'device_punch_inbox', 'device_heartbeat',
                                      'device_user', 'device_fingerprint'];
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
