-- V2_033__machine_assignment_multi_select.sql

-- Alter columns to support comma-separated strings (multi-select)
ALTER TABLE emp_machine_assignment
    ALTER COLUMN work_capacity_id TYPE VARCHAR(255),
    ALTER COLUMN job_detail_id TYPE VARCHAR(255);

-- Rename columns to indicate they can hold multiple IDs
ALTER TABLE emp_machine_assignment
    RENAME COLUMN work_capacity_id TO work_capacity_ids;

ALTER TABLE emp_machine_assignment
    RENAME COLUMN job_detail_id TO job_detail_ids;
