ALTER TABLE recruitment_application
ADD COLUMN interview_configuration_id BIGINT,
ADD COLUMN current_round INTEGER DEFAULT 0,
ADD COLUMN interview_schedule_date TIMESTAMP;

ALTER TABLE recruitment_application
ADD CONSTRAINT fk_app_interview_config
FOREIGN KEY (interview_configuration_id) REFERENCES recruitment_interview_configuration(id) ON DELETE SET NULL;

ALTER TABLE recruitment_application_remark
ADD COLUMN interview_round INTEGER;
