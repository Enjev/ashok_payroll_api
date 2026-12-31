-- Biometric machines call in every few seconds, so their "last seen" time and the counters they report
-- filled the change log. Those columns are now bookkeeping, like updated_at: a row whose only changes are
-- these is not logged. Real changes to a machine (name, status, address, going offline) still are.

CREATE OR REPLACE FUNCTION sys_record_change()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    -- Bookkeeping columns: a row whose only changes are these is not worth a log entry.
    noise TEXT[] := ARRAY['updated_by', 'updated_date_time', 'updated_at',
                          'last_active_at', 'last_login_at', 'is_logged_in', 'session_version',
                          'is_stale', 'stale_since'];
    old_row JSONB;
    new_row JSONB;
    before_values JSONB;
    after_values  JSONB;
    key_text TEXT;
BEGIN
    IF TG_TABLE_NAME = 'attendance_devices' THEN
        noise := noise || ARRAY['last_seen_at', 'last_punch_at', 'clock_drift_seconds', 'user_count',
                                'log_count', 'fingerprint_count', 'face_count'];
    ELSIF TG_TABLE_NAME = 'emp_attend_monthly_summary' THEN
        noise := noise || ARRAY['last_consolidated_at'];
    END IF;

    IF TG_OP <> 'INSERT' THEN old_row := to_jsonb(OLD); END IF;
    IF TG_OP <> 'DELETE' THEN new_row := to_jsonb(NEW); END IF;

    IF TG_OP = 'UPDATE' THEN
        SELECT jsonb_object_agg(n.key, old_row -> n.key), jsonb_object_agg(n.key, n.value)
          INTO before_values, after_values
          FROM jsonb_each(new_row) n
         WHERE n.value IS DISTINCT FROM old_row -> n.key
           AND n.key <> ALL (noise);
        IF after_values IS NULL THEN
            RETURN NULL;
        END IF;
    ELSE
        before_values := old_row;
        after_values  := new_row;
    END IF;

    SELECT string_agg(k || '=' || COALESCE(COALESCE(new_row, old_row) ->> k, ''), ',' ORDER BY ord)
      INTO key_text
      FROM unnest(TG_ARGV) WITH ORDINALITY AS pk(k, ord);

    PERFORM sys_write_change(TG_OP::VARCHAR, TG_TABLE_NAME::VARCHAR, key_text,
                             sys_mask_secrets(before_values), sys_mask_secrets(after_values));
    RETURN NULL;
END $$;
