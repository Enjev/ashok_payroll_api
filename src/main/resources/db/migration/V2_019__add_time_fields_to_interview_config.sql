ALTER TABLE recruitment_interview_configuration
ADD COLUMN IF NOT EXISTS from_time VARCHAR(50),
ADD COLUMN IF NOT EXISTS to_time VARCHAR(50);
