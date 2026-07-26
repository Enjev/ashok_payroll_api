-- TAMS: Create Attendance Tables (Daily Summary and Raw Punch)

-- EMP_ATTEND_DAILY_SUMMARY: Processed daily attendance summary
CREATE TABLE emp_attend_daily_summary (
    summary_id BIGSERIAL PRIMARY KEY,
    emp_no VARCHAR(20) NOT NULL REFERENCES emp_master(emp_no),
    branch_id INTEGER NOT NULL REFERENCES master_branch(branch_id),
    attend_date DATE NOT NULL,
    shift_id INTEGER REFERENCES master_shift(id),
    first_in_time TIME,
    last_out_time TIME,
    total_work_hours DECIMAL(5,2),
    status VARCHAR(30) DEFAULT 'ABSENT' NOT NULL,
    is_late_entry BOOLEAN DEFAULT FALSE NOT NULL,
    is_early_exit BOOLEAN DEFAULT FALSE NOT NULL,
    overtime_mins INTEGER DEFAULT 0,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,
    CONSTRAINT uk_summary_emp_date UNIQUE (emp_no, attend_date)
);

CREATE INDEX idx_summary_emp ON emp_attend_daily_summary(emp_no);
CREATE INDEX idx_summary_branch ON emp_attend_daily_summary(branch_id);
CREATE INDEX idx_summary_date ON emp_attend_daily_summary(attend_date);
CREATE INDEX idx_summary_status ON emp_attend_daily_summary(status);

-- EMP_ATTEND_RAW_PUNCH: Raw biometric punch records
CREATE TABLE emp_attend_raw_punch (
    punch_id BIGSERIAL PRIMARY KEY,
    emp_no VARCHAR(20) NOT NULL REFERENCES emp_master(emp_no),
    branch_id INTEGER NOT NULL REFERENCES master_branch(branch_id),
    punch_time TIMESTAMP NOT NULL,
    punch_direction VARCHAR(10) NOT NULL CHECK (punch_direction IN ('IN', 'OUT')),
    device_id VARCHAR(50),
    punch_location VARCHAR(255),
    summary_id BIGINT REFERENCES emp_attend_daily_summary(summary_id),
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_punch_emp ON emp_attend_raw_punch(emp_no);
CREATE INDEX idx_punch_branch ON emp_attend_raw_punch(branch_id);
CREATE INDEX idx_punch_time ON emp_attend_raw_punch(punch_time);
CREATE INDEX idx_punch_summary ON emp_attend_raw_punch(summary_id);

