-- Migration: V1_080__ALTER_EMP_JOB_DETAIL_ACCOMMODATION
-- Purpose: Add accommodation_fk column to emp_job_detail and remove old accommodation_type if it existed

ALTER TABLE emp_job_detail
DROP COLUMN IF EXISTS accommodation_type,
ADD COLUMN accommodation_fk INT REFERENCES master_common_lookup(lookup_id);
