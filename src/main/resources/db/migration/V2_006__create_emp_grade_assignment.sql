CREATE TABLE emp_grade_assignment (
    id SERIAL PRIMARY KEY,
    emp_no VARCHAR(50) NOT NULL,
    work_grade_id INTEGER NOT NULL,
    effective_date DATE NOT NULL,
    status VARCHAR(50) DEFAULT 'ACTIVE',
    skill VARCHAR(50),
    additional_work_grade_id INTEGER,
    increment_salary NUMERIC(15, 2),
    total_salary NUMERIC(15, 2),
    created_by VARCHAR(50),
    created_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(50),
    updated_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_grade_assign_emp FOREIGN KEY (emp_no) REFERENCES emp_master (emp_no),
    CONSTRAINT fk_grade_assign_grade FOREIGN KEY (work_grade_id) REFERENCES master_work_grade (work_grade_id),
    CONSTRAINT fk_grade_assign_addl_grade FOREIGN KEY (additional_work_grade_id) REFERENCES master_work_grade (work_grade_id)
);

CREATE TABLE emp_grade_assignment_aud (
    id BIGINT NOT NULL,
    rev INTEGER NOT NULL,
    revtype SMALLINT,
    emp_no VARCHAR(50),
    work_grade_id INTEGER,
    effective_date DATE,
    status VARCHAR(50),
    skill VARCHAR(50),
    additional_work_grade_id INTEGER,
    increment_salary NUMERIC(15, 2),
    total_salary NUMERIC(15, 2),
    PRIMARY KEY (id, rev),
    CONSTRAINT fk_grade_assign_aud_rev FOREIGN KEY (rev) REFERENCES revinfo (rev)
);
