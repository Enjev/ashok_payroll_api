CREATE TABLE IF NOT EXISTS emp_exit_settlement (
    id BIGSERIAL PRIMARY KEY,
    emp_no VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no),
    exit_id INTEGER NOT NULL REFERENCES emp_exit_detail(id),
    settlement_date DATE NOT NULL,
    -- Earning Components
    final_month_salary NUMERIC(12,2) DEFAULT 0,
    leave_encashment_amount NUMERIC(12,2) DEFAULT 0,
    gratuity_amount NUMERIC(12,2) DEFAULT 0,
    notice_period_payout NUMERIC(12,2) DEFAULT 0,
    other_earnings NUMERIC(12,2) DEFAULT 0,
    -- Deduction Components
    notice_period_recovery NUMERIC(12,2) DEFAULT 0,
    asset_recovery NUMERIC(12,2) DEFAULT 0,
    other_deductions NUMERIC(12,2) DEFAULT 0,
    -- Totals
    net_settlement_amount NUMERIC(12,2) NOT NULL,
    -- Audit & Approval
    status VARCHAR(20) DEFAULT 'DRAFT',
    approved_by VARCHAR(100),
    approved_at TIMESTAMP,
    notice_period_required_days INT DEFAULT 0,
    notice_period_served_days INT DEFAULT 0,
    remarks TEXT,
    version BIGINT DEFAULT 0,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,
    CONSTRAINT uq_emp_exit_settlement UNIQUE (emp_no, exit_id)
);

CREATE INDEX IF NOT EXISTS idx_emp_exit_settlement_emp_no ON emp_exit_settlement(emp_no);
CREATE INDEX IF NOT EXISTS idx_emp_exit_settlement_status ON emp_exit_settlement(status);
