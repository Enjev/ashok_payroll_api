-- V2_033__machine_assignment_multi_select.sql
--
-- Guarded: on environments whose schema was built by Hibernate ddl-auto before
-- Flyway actually ran, the columns were already created with the target names
-- (work_capacity_ids, job_detail_ids) directly, so the unguarded type-change and
-- rename fail with "column ... does not exist".

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'emp_machine_assignment' AND column_name = 'work_capacity_id') THEN
        ALTER TABLE emp_machine_assignment ALTER COLUMN work_capacity_id TYPE VARCHAR(255);
        ALTER TABLE emp_machine_assignment RENAME COLUMN work_capacity_id TO work_capacity_ids;
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'emp_machine_assignment' AND column_name = 'job_detail_id') THEN
        ALTER TABLE emp_machine_assignment ALTER COLUMN job_detail_id TYPE VARCHAR(255);
        ALTER TABLE emp_machine_assignment RENAME COLUMN job_detail_id TO job_detail_ids;
    END IF;
END $$;
