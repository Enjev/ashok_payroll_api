CREATE TABLE master_job_detail (
    job_detail_id SERIAL PRIMARY KEY,
    job_name VARCHAR(255) NOT NULL,
    description TEXT,
    is_active INTEGER DEFAULT 1,
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    created_by VARCHAR(50),
    updated_by VARCHAR(50)
);

CREATE TABLE master_work_grade (
    work_grade_id SERIAL PRIMARY KEY,
    grade VARCHAR(100) NOT NULL,
    division_id BIGINT,
    department_id BIGINT,
    work_capacity_id BIGINT,
    job_detail_id BIGINT,
    efficiency DECIMAL(10,2),
    salary DECIMAL(15,2),
    is_active INTEGER DEFAULT 1,
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    created_by VARCHAR(50),
    updated_by VARCHAR(50)
);
