CREATE TABLE emp_performance_logs (
    id BIGSERIAL PRIMARY KEY,
    emp_no VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no),
    manager_emp_no VARCHAR(10),
    log_type VARCHAR(50),
    title VARCHAR(255),
    description VARCHAR(1000),
    log_date DATE,
    image_url VARCHAR(500),
    created_by VARCHAR(100),
    created_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP WITHOUT TIME ZONE
);

CREATE INDEX idx_emp_perf_logs_emp_no ON emp_performance_logs(emp_no);
CREATE INDEX idx_emp_perf_logs_manager ON emp_performance_logs(manager_emp_no);
