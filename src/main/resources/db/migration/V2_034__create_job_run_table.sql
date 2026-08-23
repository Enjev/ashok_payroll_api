-- Phase 3 Audit: Background Job Tracking and Locking
-- Creates a table to track background jobs, acting as both an audit log and a distributed lock.

CREATE TABLE IF NOT EXISTS sys_job_run (
    id                BIGSERIAL PRIMARY KEY,
    job_type          VARCHAR(50) NOT NULL,
    period            VARCHAR(20) NOT NULL,
    status            VARCHAR(20) NOT NULL, -- RUNNING, COMPLETED, FAILED
    trigger_type      VARCHAR(20) NOT NULL, -- CRON, MANUAL
    triggered_by      VARCHAR(10),
    started_at        TIMESTAMP NOT NULL,
    finished_at       TIMESTAMP,
    employees_total   INTEGER DEFAULT 0,
    employees_ok      INTEGER DEFAULT 0,
    employees_failed  INTEGER DEFAULT 0,
    employees_skipped INTEGER DEFAULT 0,
    remarks           TEXT,
    
    created_by        VARCHAR(50),
    created_date_time TIMESTAMP,
    updated_by        VARCHAR(50),
    updated_date_time TIMESTAMP
);

-- Partial unique index to enforce that only ONE job of a specific type and period can be RUNNING at a time.
-- This is our distributed lock.
CREATE UNIQUE INDEX IF NOT EXISTS idx_sys_job_run_active_lock 
ON sys_job_run (job_type, period) 
WHERE status = 'RUNNING';

CREATE INDEX IF NOT EXISTS idx_sys_job_run_type_period ON sys_job_run (job_type, period);
