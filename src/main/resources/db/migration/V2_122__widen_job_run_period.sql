-- ════════════════════════════════════════════════════════════════════════════════════════════
--  sys_job_run.period: 20 characters was too short for a date range
--
--  A range run is labelled "2026-09-01_to_2026-09-27" (24 characters). The insert failed with
--  "value too long for type character varying(20)", and the job lock reported that failure as
--  "A job of type 'ATTENDANCE_RANGE' is already running" — so /attendance/process/daily/range
--  could never start a multi-day run. The other range entry point truncated its label to 20
--  characters instead, which made different ranges share one label and block each other.
--
--  64 characters covers every label the application builds, including a per-employee range
--  ("2026-09-01..2026-09-30:EMP-NO"). The partial unique index on (job_type, period) that acts
--  as the job lock is rebuilt by PostgreSQL as part of the type change.
-- ════════════════════════════════════════════════════════════════════════════════════════════

ALTER TABLE sys_job_run ALTER COLUMN period TYPE VARCHAR(64);
