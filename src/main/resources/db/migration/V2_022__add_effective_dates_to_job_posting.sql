ALTER TABLE recruitment_job_posting ADD COLUMN IF NOT EXISTS effective_from VARCHAR(50);
ALTER TABLE recruitment_job_posting ADD COLUMN IF NOT EXISTS effective_to VARCHAR(50);
