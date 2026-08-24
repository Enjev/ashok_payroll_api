-- ============================================================
-- V2_059: eSSL Sync — composite unique index + sync run log
-- ============================================================
-- (1) Add composite unique index on raw punch table so that
--     dedup is enforced at DB level, not just application level.
--     The unique identity per the procedure doc is:
--         employee + device + punch_time
-- ============================================================

-- Drop old single-column duplicate if it exists (non-fatal)
DO $$
DECLARE
    dup_count INTEGER;
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_indexes
        WHERE tablename = 'emp_attend_raw_punch'
          AND indexname = 'uq_punch_emp_device_time'
    ) THEN
        -- Some environments carry real duplicate rows on (emp_no, device_id,
        -- punch_time) — e.g. staging has leftover load-test data under
        -- device_id 'K6-TEST' — which would make the unique index below fail
        -- outright. Rather than a migration silently deleting rows on a
        -- heuristic, skip enforcing the constraint wherever duplicates exist
        -- and leave a clear signal; app-level dedup (the previous behavior)
        -- still applies either way. Once the data is cleaned up (manually,
        -- by whoever owns that decision), the next boot creates the index.
        SELECT COUNT(*) INTO dup_count
        FROM (
            SELECT emp_no, device_id, punch_time
            FROM emp_attend_raw_punch
            GROUP BY emp_no, device_id, punch_time
            HAVING COUNT(*) > 1
        ) d;

        IF dup_count = 0 THEN
            CREATE UNIQUE INDEX uq_punch_emp_device_time
                ON emp_attend_raw_punch (emp_no, device_id, punch_time);
        ELSE
            RAISE NOTICE 'Skipping uq_punch_emp_device_time: % duplicate (emp_no, device_id, punch_time) group(s) still present in emp_attend_raw_punch. Clean those up, then this index will be created on the next deploy.', dup_count;
        END IF;
    END IF;
END;
$$;

-- ============================================================
-- (2) essl_sync_run_log — one row per sync batch received
--     Used by GET /api/v1/attendance/sync/status
-- ============================================================
CREATE TABLE IF NOT EXISTS essl_sync_run_log (
    run_id          BIGSERIAL PRIMARY KEY,
    agent_id        VARCHAR(100),                      -- optional: identifies the sync agent instance
    received_at     TIMESTAMP    NOT NULL DEFAULT NOW(),
    total_received  INT          NOT NULL DEFAULT 0,
    accepted        INT          NOT NULL DEFAULT 0,
    duplicates_skipped INT       NOT NULL DEFAULT 0,
    errors          INT          NOT NULL DEFAULT 0,
    last_punch_time TIMESTAMP,                         -- latest punch timestamp in the batch
    status          VARCHAR(20)  NOT NULL DEFAULT 'COMPLETED', -- COMPLETED | PARTIAL | FAILED
    error_detail    TEXT                               -- if status=FAILED, reason
);

CREATE INDEX IF NOT EXISTS idx_essl_sync_run_log_received_at
    ON essl_sync_run_log (received_at DESC);
