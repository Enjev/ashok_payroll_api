ALTER TABLE recruitment_job_posting ADD COLUMN IF NOT EXISTS client_name VARCHAR(255);
ALTER TABLE recruitment_job_posting ADD COLUMN IF NOT EXISTS account_manager VARCHAR(255);
ALTER TABLE recruitment_job_posting ADD COLUMN IF NOT EXISTS date_opened VARCHAR(255);
ALTER TABLE recruitment_job_posting ADD COLUMN IF NOT EXISTS job_type VARCHAR(255);
ALTER TABLE recruitment_job_posting ADD COLUMN IF NOT EXISTS work_experience VARCHAR(255);
ALTER TABLE recruitment_job_posting ADD COLUMN IF NOT EXISTS required_skills TEXT;
