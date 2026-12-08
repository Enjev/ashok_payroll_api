-- Change log: every insert, update and delete on application tables, written by the database itself
-- so that JPA writes, bulk @Modifying queries, JdbcTemplate SQL and cascaded deletes are all caught.
--
-- Who made the change comes from session settings the application stamps on each connection it
-- hands out (see ActorTaggingDataSource):
--   app.actor = login name          a signed-in user
--   app.actor = ''                  the application itself (scheduled job, migration)  -> SYSTEM
--   app.actor never set             someone connected to the database directly         -> DB:<role>
--
-- Triggers are attached by sys_attach_change_log(), called from afterMigrate.sql, so tables added
-- by later migrations are covered without anyone remembering to do it.

CREATE TABLE sys_change_log (
    id           BIGSERIAL PRIMARY KEY,
    occurred_at  TIMESTAMPTZ  NOT NULL DEFAULT clock_timestamp(),
    action       VARCHAR(20)  NOT NULL,
    table_name   VARCHAR(63),
    record_key   TEXT,
    old_values   JSONB,
    new_values   JSONB,
    username     VARCHAR(100) NOT NULL,
    ip_address   VARCHAR(45),
    request_id   VARCHAR(100),
    request_path VARCHAR(500),
    tx_id        BIGINT       NOT NULL DEFAULT txid_current()
);

CREATE INDEX idx_change_log_time   ON sys_change_log (occurred_at DESC);
CREATE INDEX idx_change_log_user   ON sys_change_log (username, occurred_at DESC);
CREATE INDEX idx_change_log_record ON sys_change_log (table_name, record_key);

-- The one place that decides who a change belongs to; used by the triggers and by login events.
CREATE OR REPLACE FUNCTION sys_write_change(
    p_action VARCHAR, p_table VARCHAR, p_key TEXT, p_old JSONB, p_new JSONB, p_username VARCHAR DEFAULT NULL)
RETURNS VOID LANGUAGE plpgsql AS $$
DECLARE
    actor TEXT := current_setting('app.actor', true);
BEGIN
    INSERT INTO sys_change_log (action, table_name, record_key, old_values, new_values,
                                username, ip_address, request_id, request_path)
    VALUES (p_action, p_table, p_key, p_old, p_new,
            left(COALESCE(p_username,
                          CASE WHEN actor IS NULL THEN 'DB:' || session_user
                               WHEN actor = ''    THEN 'SYSTEM'
                               ELSE actor END), 100),
            left(NULLIF(current_setting('app.ip', true), ''), 45),
            left(NULLIF(current_setting('app.request_id', true), ''), 100),
            left(NULLIF(current_setting('app.request_path', true), ''), 500));
END $$;

-- Secrets are recorded as changed, never as values.
CREATE OR REPLACE FUNCTION sys_mask_secrets(p_row JSONB)
RETURNS JSONB LANGUAGE sql IMMUTABLE AS $$
    SELECT jsonb_object_agg(key,
               CASE WHEN key ~ '(password_hash|pin_hash|^password$|^pin$|otp_code|token|secret|api_key)'
                         AND value <> 'null'::jsonb
                    THEN '"***"'::jsonb
                    ELSE value END)
    FROM jsonb_each(p_row)
$$;

-- Trigger arguments are the table's primary key columns.
CREATE OR REPLACE FUNCTION sys_record_change()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE
    -- Bookkeeping columns: a row whose only changes are these is not worth a log entry.
    noise CONSTANT TEXT[] := ARRAY['updated_by', 'updated_date_time', 'updated_at',
                                   'last_active_at', 'last_login_at', 'is_logged_in', 'session_version',
                                   'is_stale', 'stale_since'];
    old_row JSONB;
    new_row JSONB;
    before_values JSONB;
    after_values  JSONB;
    key_text TEXT;
BEGIN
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

CREATE OR REPLACE FUNCTION sys_record_truncate()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    PERFORM sys_write_change('TRUNCATE', TG_TABLE_NAME::VARCHAR, NULL, NULL, NULL);
    RETURN NULL;
END $$;

-- Adds the triggers to every table that does not have them yet. Safe to run repeatedly.
CREATE OR REPLACE FUNCTION sys_attach_change_log()
RETURNS INTEGER LANGUAGE plpgsql AS $$
DECLARE
    -- The log itself, Flyway/Envers bookkeeping, one-time secrets and raw machine logs.
    excluded CONSTANT TEXT[] := ARRAY['sys_change_log', 'flyway_schema_history', 'revinfo',
                                      'auth_otp_token', 'password_reset_tokens', 'auth_password_history',
                                      'attendance_device_logs', 'essl_sync_run_log'];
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

-- Entries cannot be edited or removed through the application.
CREATE OR REPLACE FUNCTION sys_change_log_is_append_only()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'sys_change_log is append-only';
END $$;

CREATE TRIGGER trg_change_log_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON sys_change_log
    FOR EACH STATEMENT EXECUTE FUNCTION sys_change_log_is_append_only();
