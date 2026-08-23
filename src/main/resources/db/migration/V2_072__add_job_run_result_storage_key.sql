-- Bulk personal-file export needs somewhere to hand back its result.
--
-- sys_job_run already tracks status and per-employee counters, which is everything a
-- progress poll needs except the artifact itself: a bulk run produces one zip of the
-- generated PDFs, and the client has to be able to download it once the run finishes.
-- Stashing that key in `remarks` (a free-text audit field) would overload a column that
-- other jobs already append prose to, so it gets its own column.
--
-- Nullable and additive: every existing job type simply leaves it null, and no existing
-- row or query changes behaviour.
--
-- Guarded with IF NOT EXISTS because this schema's history predates Flyway being wired up
-- correctly — Hibernate's ddl-auto created objects ahead of the migrations that claim to
-- create them, so migrations here must tolerate the object already existing.

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_name = 'sys_job_run' AND column_name = 'result_storage_key'
    ) THEN
        ALTER TABLE sys_job_run ADD COLUMN result_storage_key VARCHAR(500);

        COMMENT ON COLUMN sys_job_run.result_storage_key IS
            'Object key of the artifact this run produced (e.g. the zip of a bulk report export). Null for jobs that produce no downloadable artifact.';
    END IF;
END;
$$;
