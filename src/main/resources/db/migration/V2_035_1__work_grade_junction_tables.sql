-- V2_035: Migrate work_grade multi-select from comma-string columns to proper junction tables
-- This replaces the anti-pattern of storing "2,3,4" as VARCHAR with normalized junction tables.

-- 1. Create junction table for work_grade <-> work_capacity
CREATE TABLE IF NOT EXISTS master_work_grade_capacity (
    work_grade_id INTEGER NOT NULL,
    capacity_id   INTEGER NOT NULL,
    PRIMARY KEY (work_grade_id, capacity_id),
    CONSTRAINT fk_wgc_work_grade FOREIGN KEY (work_grade_id)
        REFERENCES master_work_grade(work_grade_id) ON DELETE CASCADE,
    CONSTRAINT fk_wgc_capacity FOREIGN KEY (capacity_id)
        REFERENCES master_work_capacity(capacity_id) ON DELETE CASCADE
);

-- 2. Create junction table for work_grade <-> job_detail
CREATE TABLE IF NOT EXISTS master_work_grade_job_detail (
    work_grade_id  INTEGER NOT NULL,
    job_detail_id  INTEGER NOT NULL,
    PRIMARY KEY (work_grade_id, job_detail_id),
    CONSTRAINT fk_wgjd_work_grade FOREIGN KEY (work_grade_id)
        REFERENCES master_work_grade(work_grade_id) ON DELETE CASCADE,
    CONSTRAINT fk_wgjd_job_detail FOREIGN KEY (job_detail_id)
        REFERENCES master_job_detail(job_detail_id) ON DELETE CASCADE
);

-- 3. Migrate existing comma-separated capacity data into the junction table
-- Guarded: on the real staging DB, master_work_grade never had this column
-- under any name (see V2_034_1) — nothing to migrate there.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'master_work_grade' AND column_name = 'work_capacity_id') THEN
        INSERT INTO master_work_grade_capacity (work_grade_id, capacity_id)
        SELECT
            wg.work_grade_id,
            CAST(TRIM(unnest(string_to_array(NULLIF(wg.work_capacity_id, ''), ','))) AS INTEGER)
        FROM master_work_grade wg
        WHERE wg.work_capacity_id IS NOT NULL AND wg.work_capacity_id <> ''
        ON CONFLICT (work_grade_id, capacity_id) DO NOTHING;
    END IF;
END $$;

-- 4. Migrate existing comma-separated job detail data into the junction table
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'master_work_grade' AND column_name = 'job_detail_id') THEN
        INSERT INTO master_work_grade_job_detail (work_grade_id, job_detail_id)
        SELECT
            wg.work_grade_id,
            CAST(TRIM(unnest(string_to_array(NULLIF(wg.job_detail_id, ''), ','))) AS INTEGER)
        FROM master_work_grade wg
        WHERE wg.job_detail_id IS NOT NULL AND wg.job_detail_id <> ''
        ON CONFLICT (work_grade_id, job_detail_id) DO NOTHING;
    END IF;
END $$;

-- 5. Drop the now-redundant comma-string columns
ALTER TABLE master_work_grade DROP COLUMN IF EXISTS work_capacity_id;
ALTER TABLE master_work_grade DROP COLUMN IF EXISTS job_detail_id;
