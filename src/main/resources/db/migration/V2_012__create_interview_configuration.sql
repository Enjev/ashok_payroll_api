CREATE TABLE IF NOT EXISTS recruitment_interview_configuration (
    id BIGSERIAL PRIMARY KEY,
    name VARCHAR(255) NOT NULL,
    department_name VARCHAR(255),
    job_title VARCHAR(255),
    from_date DATE,
    to_date DATE,
    job_posting_id BIGINT NOT NULL,
    number_of_rounds INTEGER NOT NULL DEFAULT 1,
    status VARCHAR(50) NOT NULL DEFAULT 'OPEN',
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_date_time TIMESTAMP,
    created_by VARCHAR(100),
    updated_by VARCHAR(100),
    CONSTRAINT fk_interview_job_posting FOREIGN KEY (job_posting_id) REFERENCES recruitment_job_posting(id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS recruitment_interview_interviewers (
    interview_configuration_id BIGINT NOT NULL,
    interviewer VARCHAR(255),
    CONSTRAINT fk_interviewer_config FOREIGN KEY (interview_configuration_id) REFERENCES recruitment_interview_configuration(id) ON DELETE CASCADE
);
