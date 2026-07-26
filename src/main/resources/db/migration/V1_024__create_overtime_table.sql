-- TAMS: Create Overtime Table

CREATE TABLE emp_overtime (
    overtime_id BIGSERIAL PRIMARY KEY,
    emp_no VARCHAR(20) NOT NULL REFERENCES emp_master(emp_no),
    branch_id INTEGER NOT NULL REFERENCES master_branch(branch_id),
    overtime_date DATE NOT NULL,
    summary_id BIGINT REFERENCES emp_attend_daily_summary(summary_id),
    ot_start_time TIME NOT NULL,
    ot_end_time TIME NOT NULL,
    ot_minutes INTEGER NOT NULL,
    ot_rate_multiplier DECIMAL(3,1) DEFAULT 1.0,
    approver_emp_no VARCHAR(20) REFERENCES emp_master(emp_no),
    approved_at TIMESTAMP,
    status VARCHAR(20) DEFAULT 'PENDING' NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    reason TEXT,
    comments TEXT,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_ot_emp ON emp_overtime(emp_no);
CREATE INDEX idx_ot_branch ON emp_overtime(branch_id);
CREATE INDEX idx_ot_date ON emp_overtime(overtime_date);
CREATE INDEX idx_ot_status ON emp_overtime(status);
CREATE INDEX idx_ot_approver ON emp_overtime(approver_emp_no);

