CREATE TABLE IF NOT EXISTS emp_attend_decide_staging (
    decide_id BIGSERIAL PRIMARY KEY,
    summary_id BIGINT NOT NULL,
    emp_no VARCHAR(100) NOT NULL,
    branch_id INTEGER NOT NULL,
    attend_date DATE NOT NULL,

    -- Original values
    original_in_time TIME,
    original_out_time TIME,
    original_ot_mins INTEGER DEFAULT 0,
    original_work_hours DECIMAL(5,2),
    original_status VARCHAR(30),

    -- Admin decided values
    decided_in_time TIME,
    decided_out_time TIME,
    decided_ot_mins INTEGER,
    decided_work_hours DECIMAL(5,2),
    decided_status VARCHAR(30),

    -- Flag & decision
    flag_type VARCHAR(50) NOT NULL,
    decision VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    decided_by VARCHAR(50),
    decided_at TIMESTAMP,
    admin_remarks TEXT,

    -- Display helpers
    shift_name VARCHAR(100),
    emp_name VARCHAR(200),

    -- Audit fields
    created_by VARCHAR(100),
    created_date_time TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,

    CONSTRAINT fk_decide_staging_summary FOREIGN KEY (summary_id) REFERENCES emp_attend_daily_summary(summary_id),
    CONSTRAINT fk_decide_staging_emp FOREIGN KEY (emp_no) REFERENCES emp_master(emp_no),
    CONSTRAINT fk_decide_staging_branch FOREIGN KEY (branch_id) REFERENCES master_branch(branch_id),
    CONSTRAINT uk_decide_summary_flag UNIQUE (summary_id, flag_type)
);

CREATE INDEX IF NOT EXISTS idx_decide_emp ON emp_attend_decide_staging(emp_no);
CREATE INDEX IF NOT EXISTS idx_decide_date ON emp_attend_decide_staging(attend_date);
CREATE INDEX IF NOT EXISTS idx_decide_decision ON emp_attend_decide_staging(decision);
CREATE INDEX IF NOT EXISTS idx_decide_flag ON emp_attend_decide_staging(flag_type);
CREATE INDEX IF NOT EXISTS idx_decide_summary ON emp_attend_decide_staging(summary_id);
CREATE INDEX IF NOT EXISTS idx_decide_branch ON emp_attend_decide_staging(branch_id);
