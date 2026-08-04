-- V2_034__work_grade_multi_select.sql

-- Alter columns to support comma-separated strings (multi-select)
ALTER TABLE master_work_grade
    ALTER COLUMN work_capacity_id TYPE VARCHAR(255),
    ALTER COLUMN job_detail_id TYPE VARCHAR(255);
