-- Faces on biometric machines, so they can be copied between machines like fingerprints.
--
--   attendance_devices      what each machine reports about itself on every call: how many
--                           fingerprints and faces it holds, and which fingerprint and face system
--                           (algorithm version) it uses. Faces only work between machines with the
--                           same face system.
--   device_face             face templates read from a machine, in the format the machine sent them
--                           (FACE table lines, or BIODATA with a face type), so they can be written
--                           to another machine the same way. Never sent to the browser, and kept out
--                           of the app-wide change log like fingerprints.

ALTER TABLE attendance_devices ADD COLUMN IF NOT EXISTS fingerprint_count INTEGER;
ALTER TABLE attendance_devices ADD COLUMN IF NOT EXISTS face_count INTEGER;
ALTER TABLE attendance_devices ADD COLUMN IF NOT EXISTS fingerprint_algorithm VARCHAR(20);
ALTER TABLE attendance_devices ADD COLUMN IF NOT EXISTS face_algorithm VARCHAR(20);

CREATE TABLE IF NOT EXISTS device_face (
    face_id               BIGSERIAL PRIMARY KEY,
    device_id             BIGINT       NOT NULL REFERENCES attendance_devices (device_id),
    pin                   VARCHAR(50)  NOT NULL,
    template_format       VARCHAR(10)  NOT NULL,
    bio_type              INTEGER      NOT NULL DEFAULT 0,
    face_no               INTEGER      NOT NULL DEFAULT 0,
    face_index            INTEGER      NOT NULL,
    template              TEXT         NOT NULL,
    template_size         INTEGER,
    valid_flag            INTEGER,
    major_ver             VARCHAR(10),
    minor_ver             VARCHAR(10),
    copied_from_device_id BIGINT,
    received_at           TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT now(),
    CONSTRAINT uq_device_face UNIQUE (device_id, pin, template_format, bio_type, face_no, face_index)
);

CREATE INDEX IF NOT EXISTS idx_device_face_device_pin ON device_face (device_id, pin);

ALTER TABLE device_person_copy ADD COLUMN IF NOT EXISTS faces_sent INTEGER;
ALTER TABLE device_person_copy ADD COLUMN IF NOT EXISTS faces_note VARCHAR(300);

-- ── change log: face templates must not be copied into the app-wide change log ───────────────────

CREATE OR REPLACE FUNCTION sys_attach_change_log()
RETURNS INTEGER LANGUAGE plpgsql AS $$
DECLARE
    -- The log itself, Flyway/Envers bookkeeping, one-time secrets, raw machine logs and biometric data.
    excluded CONSTANT TEXT[] := ARRAY['sys_change_log', 'flyway_schema_history', 'revinfo',
                                      'auth_otp_token', 'password_reset_tokens', 'auth_password_history',
                                      'attendance_device_logs', 'essl_sync_run_log',
                                      'device_punch_inbox', 'device_heartbeat',
                                      'device_user', 'device_fingerprint', 'device_face'];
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
