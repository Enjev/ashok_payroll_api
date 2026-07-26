CREATE TABLE IF NOT EXISTS emp_exit_detail (
    id SERIAL PRIMARY KEY,
    emp_no VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no) ON DELETE CASCADE,
    last_working_day DATE NOT NULL,
    reason_for_exit VARCHAR(50) NOT NULL,
    other_reason VARCHAR(255),
    personal_email_address VARCHAR(100) NOT NULL,
    resignation_letter_path VARCHAR(500),
    notes TEXT,
    status VARCHAR(20),
    
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_emp_exit_detail_emp_no ON emp_exit_detail(emp_no);
