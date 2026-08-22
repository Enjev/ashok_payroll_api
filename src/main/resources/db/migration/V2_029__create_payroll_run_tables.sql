-- V2_029__create_payroll_run_tables.sql
-- Create Payroll Run architecture for robust payroll lifecycle management

CREATE TABLE IF NOT EXISTS payroll_run (
    id BIGSERIAL PRIMARY KEY,
    pay_month VARCHAR(7) NOT NULL,
    run_type VARCHAR(20) NOT NULL DEFAULT 'FULL_RUN',
    status VARCHAR(20) NOT NULL,
    remarks TEXT,
    
    triggered_by VARCHAR(50) NOT NULL,
    triggered_at TIMESTAMP NOT NULL,
    
    approved_by VARCHAR(50),
    approved_at TIMESTAMP,
    
    published_by VARCHAR(50),
    published_at TIMESTAMP,
    
    reverted_by VARCHAR(50),
    reverted_at TIMESTAMP,
    
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(50),
    updated_by VARCHAR(50),
    is_active BOOLEAN NOT NULL DEFAULT true,
    
    CONSTRAINT fk_pr_triggered_by FOREIGN KEY (triggered_by) REFERENCES emp_master(emp_no),
    CONSTRAINT fk_pr_approved_by FOREIGN KEY (approved_by) REFERENCES emp_master(emp_no),
    CONSTRAINT fk_pr_published_by FOREIGN KEY (published_by) REFERENCES emp_master(emp_no),
    CONSTRAINT fk_pr_reverted_by FOREIGN KEY (reverted_by) REFERENCES emp_master(emp_no)
);

CREATE INDEX IF NOT EXISTS idx_payroll_run_month ON payroll_run(pay_month);
CREATE INDEX IF NOT EXISTS idx_payroll_run_status ON payroll_run(status);

CREATE TABLE IF NOT EXISTS payroll_run_entry (
    id BIGSERIAL PRIMARY KEY,
    run_id BIGINT NOT NULL,
    emp_no VARCHAR(50) NOT NULL,
    
    working_days INTEGER,
    lop_days NUMERIC(5,2),
    paid_days NUMERIC(5,2),
    gross_earnings NUMERIC(15,2),
    total_deductions NUMERIC(15,2),
    net_pay NUMERIC(15,2),
    tds_deducted NUMERIC(12,2),
    pf_employee NUMERIC(12,2),
    pf_employer NUMERIC(12,2),
    esi_employee NUMERIC(12,2),
    esi_employer NUMERIC(12,2),
    
    status VARCHAR(20) NOT NULL DEFAULT 'COMPUTED',
    
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(50),
    updated_by VARCHAR(50),
    is_active BOOLEAN NOT NULL DEFAULT true,
    
    CONSTRAINT fk_pre_run FOREIGN KEY (run_id) REFERENCES payroll_run(id) ON DELETE CASCADE,
    CONSTRAINT fk_pre_emp FOREIGN KEY (emp_no) REFERENCES emp_master(emp_no),
    CONSTRAINT uq_pre_run_emp UNIQUE (run_id, emp_no)
);

CREATE INDEX IF NOT EXISTS idx_pre_run_id ON payroll_run_entry(run_id);
CREATE INDEX IF NOT EXISTS idx_pre_emp_no ON payroll_run_entry(emp_no);

CREATE TABLE IF NOT EXISTS payroll_run_entry_line (
    id BIGSERIAL PRIMARY KEY,
    entry_id BIGINT NOT NULL,
    variable_id INTEGER,
    variable_name VARCHAR(255) NOT NULL,
    line_type VARCHAR(10) NOT NULL,
    amount NUMERIC(12,2) NOT NULL,
    
    created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP,
    created_by VARCHAR(50),
    updated_by VARCHAR(50),
    is_active BOOLEAN NOT NULL DEFAULT true,
    
    CONSTRAINT fk_prel_entry FOREIGN KEY (entry_id) REFERENCES payroll_run_entry(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_prel_entry_id ON payroll_run_entry_line(entry_id);
