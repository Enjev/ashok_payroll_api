-- TAMS: Create Permission/On-Duty Table

CREATE TABLE emp_permission (
    perm_id BIGSERIAL PRIMARY KEY,
    emp_no VARCHAR(20) NOT NULL REFERENCES emp_master(emp_no),
    req_type VARCHAR(20) NOT NULL CHECK (req_type IN ('PERMISSION', 'ON_DUTY')),
    req_date DATE NOT NULL,
    from_time TIME NOT NULL,
    to_time TIME NOT NULL,
    duration_mins INTEGER NOT NULL,
    client_name VARCHAR(255),
    client_location VARCHAR(255),
    alternate_emp_name VARCHAR(100),
    reason TEXT,
    approver_emp_no VARCHAR(20) REFERENCES emp_master(emp_no),
    approved_at TIMESTAMP,
    status VARCHAR(20) DEFAULT 'PENDING' NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    comments TEXT,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_perm_emp ON emp_permission(emp_no);
CREATE INDEX idx_perm_date ON emp_permission(req_date);
CREATE INDEX idx_perm_status ON emp_permission(status);
CREATE INDEX idx_perm_approver ON emp_permission(approver_emp_no);
CREATE INDEX idx_perm_type ON emp_permission(req_type);

