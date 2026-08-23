-- Reap orphaned job rows, then finish restoring the sys_job_run lock.
--
-- V2_073 restored the non-unique lookup index but had to skip the partial UNIQUE index
-- that acts as the distributed lock, because rows already violated it: more than one row
-- per (job_type, period) still marked RUNNING.
--
-- Those are orphans, not live jobs. A job row is set to RUNNING before the work starts and
-- updated when it ends, so a process that dies mid-run (deploy, OOM, kill) leaves its row
-- RUNNING forever. Nothing in the codebase reaps them, so they accumulate — and each one
-- permanently blocks that (job_type, period) from ever being locked again once the unique
-- index exists.
--
-- Only rows older than 24 hours are touched. No legitimate job in this system runs for a
-- day, while a live job on another instance during a rolling deploy could be minutes old —
-- so the cutoff distinguishes "certainly dead" from "possibly still working" without
-- needing to know the deployment topology.
--
-- NOTE: this is a one-off repair, not a mechanism. Orphans will keep appearing until the
-- application reaps stale RUNNING rows on startup; that belongs in JobRunService, not in a
-- migration that runs once.

DO $$
DECLARE
    reaped   INTEGER;
    dup_count INTEGER;
BEGIN
    UPDATE sys_job_run
    SET status = 'FAILED',
        finished_at = COALESCE(finished_at, now()),
        remarks = COALESCE(remarks || E'\n', '')
                  || 'Marked FAILED by V2_074: still RUNNING more than 24h after it started, '
                  || 'so the process that owned it is gone.'
    WHERE status = 'RUNNING'
      AND started_at < now() - INTERVAL '24 hours';

    GET DIAGNOSTICS reaped = ROW_COUNT;
    IF reaped > 0 THEN
        RAISE NOTICE 'Reaped % orphaned RUNNING job row(s).', reaped;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes
        WHERE tablename = 'sys_job_run' AND indexname = 'idx_sys_job_run_active_lock'
    ) THEN
        SELECT COUNT(*) INTO dup_count FROM (
            SELECT job_type, period
            FROM sys_job_run
            WHERE status = 'RUNNING'
            GROUP BY job_type, period
            HAVING COUNT(*) > 1
        ) d;

        IF dup_count = 0 THEN
            CREATE UNIQUE INDEX idx_sys_job_run_active_lock
                ON sys_job_run (job_type, period)
                WHERE status = 'RUNNING';
            RAISE NOTICE 'Created idx_sys_job_run_active_lock — the job lock is active again.';
        ELSE
            RAISE NOTICE 'Still cannot create idx_sys_job_run_active_lock: % (job_type, period) group(s) have multiple RUNNING rows younger than 24h. Re-run once they finish.', dup_count;
        END IF;
    END IF;
END;
$$;
