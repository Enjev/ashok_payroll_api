-- Add missing indexes to emp_job_detail for Employee Directory filters
CREATE INDEX IF NOT EXISTS idx_job_designation ON emp_job_detail(designation_fk);
CREATE INDEX IF NOT EXISTS idx_job_division ON emp_job_detail(division_fk);
CREATE INDEX IF NOT EXISTS idx_job_category ON emp_job_detail(category_fk);
