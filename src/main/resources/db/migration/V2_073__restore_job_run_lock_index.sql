-- Restore the sys_job_run indexes that baseline drift lost.
--
-- V2_034 created sys_job_run together with a PARTIAL UNIQUE index on
-- (job_type, period) WHERE status = 'RUNNING'. That index is not decoration: it is the
-- distributed lock behind JobRunService.startJobRun, which relies on the insert failing
-- with a constraint violation to refuse a second concurrent run of the same job.
--
-- On databases baselined above 2.034 (ashok_payroll_staging_v2 is baselined at 2.067),
-- V2_034 was marked applied without ever running, and the table was instead created by
-- Hibernate's ddl-auto — which does not create partial indexes. Result: the table exists
-- with only its primary key, and every caller of startJobRun silently has no lock.
-- Verified on staging_v2: pg_indexes showed sys_job_run_pkey and nothing else, and two
-- concurrent bulk-export requests were both accepted.
--
-- This affects every job type that uses the lock (attendance, payroll runs, bulk report
-- export), so it is fixed here rather than worked around in one caller.

DO $$
DECLARE
    dup_count INTEGER;
BEGIN
    -- Non-unique lookup index: unconditionally safe.
    IF NOT EXISTS (
        SELECT 1 FROM pg_indexes
        WHERE tablename = 'sys_job_run' AND indexname = 'idx_sys_job_run_type_period'
    ) THEN
        CREATE INDEX idx_sys_job_run_type_period ON sys_job_run (job_type, period);
    END IF;

    -- The lock itself. A unique index cannot be created while rows already violate it,
    -- and a database that has been running without the lock may well have accumulated
    -- overlapping RUNNING rows. Count first and skip rather than fail the migration:
    -- resolving stale job rows is an operational decision, not something a schema
    -- migration should make by deleting audit history.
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
        ELSE
            RAISE NOTICE 'Skipping idx_sys_job_run_active_lock: % (job_type, period) group(s) still have more than one RUNNING row. Resolve those rows (they are almost certainly stale jobs that never finished), then re-run this migration or create the index by hand.', dup_count;
        END IF;
    END IF;
END;
$$;
