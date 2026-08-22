-- V2_034__work_grade_multi_select.sql
--
-- Guarded: on the real staging DB, master_work_grade has neither
-- work_capacity_id/job_detail_id nor their plural forms — that concept lives
-- on the master_work_grade_capacity / master_work_grade_job_detail junction
-- tables instead. This migration is a leftover from an abandoned design
-- direction; the unguarded ALTER COLUMN ... TYPE fails with
-- "column does not exist" on every environment that matches current reality.

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'master_work_grade' AND column_name = 'work_capacity_id') THEN
        ALTER TABLE master_work_grade ALTER COLUMN work_capacity_id TYPE VARCHAR(255);
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'master_work_grade' AND column_name = 'job_detail_id') THEN
        ALTER TABLE master_work_grade ALTER COLUMN job_detail_id TYPE VARCHAR(255);
    END IF;
END $$;
