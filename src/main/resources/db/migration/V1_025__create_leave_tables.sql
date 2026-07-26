-- TAMS: Create Leave Balance and Request Tables

-- EMP_LEAVE_BALANCE: Employee leave balances per financial year
CREATE TABLE emp_leave_balance (
    balance_id BIGSERIAL PRIMARY KEY,
    emp_no VARCHAR(20) NOT NULL REFERENCES emp_master(emp_no),
    leave_type_id INTEGER NOT NULL REFERENCES master_leave_type(leave_type_id),
    financial_year VARCHAR(10) NOT NULL,
    opening_balance DECIMAL(5,2) DEFAULT 0 NOT NULL,
    accrued_count DECIMAL(5,2) DEFAULT 0 NOT NULL,
    utilized_count DECIMAL(5,2) DEFAULT 0 NOT NULL,
    lapsed_count DECIMAL(5,2) DEFAULT 0 NOT NULL,
    encashed_count DECIMAL(5,2) DEFAULT 0 NOT NULL,
    closing_balance DECIMAL(5,2) DEFAULT 0 NOT NULL,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,
    CONSTRAINT uk_leave_bal_emp_type_year UNIQUE (emp_no, leave_type_id, financial_year)
);

CREATE INDEX idx_leave_bal_emp ON emp_leave_balance(emp_no);
CREATE INDEX idx_leave_bal_type ON emp_leave_balance(leave_type_id);
CREATE INDEX idx_leave_bal_year ON emp_leave_balance(financial_year);

-- EMP_LEAVE_REQ_HEADER: Leave request header
CREATE TABLE emp_leave_req_header (
    header_id BIGSERIAL PRIMARY KEY,
    emp_no VARCHAR(20) NOT NULL REFERENCES emp_master(emp_no),
    approver_emp_no VARCHAR(20) REFERENCES emp_master(emp_no),
    approved_at TIMESTAMP,
    alternate_emp_name VARCHAR(100),
    total_days DECIMAL(4,1) NOT NULL,
    status VARCHAR(20) DEFAULT 'PENDING' NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    comments TEXT,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_leave_req_emp ON emp_leave_req_header(emp_no);
CREATE INDEX idx_leave_req_approver ON emp_leave_req_header(approver_emp_no);
CREATE INDEX idx_leave_req_status ON emp_leave_req_header(status);

-- EMP_LEAVE_REQ_DETAIL: Leave request line items
CREATE TABLE emp_leave_req_detail (
    detail_id BIGSERIAL PRIMARY KEY,
    header_id BIGINT NOT NULL REFERENCES emp_leave_req_header(header_id) ON DELETE CASCADE,
    leave_date DATE NOT NULL,
    leave_type_id INTEGER NOT NULL REFERENCES master_leave_type(leave_type_id),
    day_portion VARCHAR(20) DEFAULT 'FULL' NOT NULL CHECK (day_portion IN ('FULL', 'FIRST_HALF', 'SECOND_HALF')),
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_leave_detail_header ON emp_leave_req_detail(header_id);
CREATE INDEX idx_leave_detail_date ON emp_leave_req_detail(leave_date);
CREATE INDEX idx_leave_detail_type ON emp_leave_req_detail(leave_type_id);

