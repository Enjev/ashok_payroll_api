-- V2_088 — Applies the schema changes that were mistakenly made by editing the
-- already-applied migrations V2_082 and V2_083.
--
-- Flyway never re-runs an applied migration, so those in-place edits were silent no-ops
-- against every existing database. On staging this left emp_performance_logs without the
-- four BaseAuditEntity columns, and Hibernate's ddl-auto=validate refused to start the
-- application (57 restart loop). This migration is the forward-only equivalent.

-- ── emp_performance_logs: adopt BaseAuditEntity ─────────────────────────────
ALTER TABLE emp_performance_logs
    ADD COLUMN IF NOT EXISTS created_by        VARCHAR(100),
    ADD COLUMN IF NOT EXISTS created_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    ADD COLUMN IF NOT EXISTS updated_by        VARCHAR(100),
    ADD COLUMN IF NOT EXISTS updated_date_time TIMESTAMP WITHOUT TIME ZONE;

-- Carry the existing rows' timestamps across before the legacy columns are dropped.
UPDATE emp_performance_logs
   SET created_date_time = COALESCE(created_date_time, created_at),
       updated_date_time = COALESCE(updated_date_time, updated_at)
 WHERE created_at IS NOT NULL OR updated_at IS NOT NULL;

ALTER TABLE emp_performance_logs
    DROP COLUMN IF EXISTS created_at,
    DROP COLUMN IF EXISTS updated_at;

-- Constrain the merit/demerit vocabulary the entity documents but never enforced.
ALTER TABLE emp_performance_logs
    DROP CONSTRAINT IF EXISTS ck_emp_perf_logs_log_type;
ALTER TABLE emp_performance_logs
    ADD CONSTRAINT ck_emp_perf_logs_log_type
        CHECK (log_type IS NULL OR log_type IN ('MERIT', 'DEMERIT'));

-- ── emp_attend_unregistered_punch: close the null-serial dedup hole ─────────
-- PostgreSQL treats NULLs as distinct in a unique index, so uq_unreg_punch_event did not
-- deduplicate punches that arrived without a device serial.
UPDATE emp_attend_unregistered_punch SET device_serial = 'UNKNOWN' WHERE device_serial IS NULL;

ALTER TABLE emp_attend_unregistered_punch
    ALTER COLUMN device_serial SET DEFAULT 'UNKNOWN',
    ALTER COLUMN device_serial SET NOT NULL,
    ALTER COLUMN resolved_emp_no TYPE VARCHAR(10);
