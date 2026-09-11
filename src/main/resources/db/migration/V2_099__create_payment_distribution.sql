-- Flyway migration: Create Payment Distribution table
CREATE TABLE IF NOT EXISTS payment_distribution (
    id BIGSERIAL PRIMARY KEY,
    emp_no VARCHAR(50) NOT NULL,
    emp_name VARCHAR(100) NOT NULL,
    salary_category VARCHAR(100) NULL,
    earnings_type VARCHAR(50) NOT NULL,
    earning_period VARCHAR(50) NOT NULL,
    paid_date DATE NOT NULL,
    paid_amount DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    bank_ac_no VARCHAR(50) NULL,
    ifsc_code VARCHAR(20) NULL,
    bank_name VARCHAR(255) NULL,
    branch_name VARCHAR(100) NULL,
    division_name VARCHAR(100) NULL,
    department_name VARCHAR(100) NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'PAID',
    remarks VARCHAR(500) NULL,
    created_by VARCHAR(100) NULL,
    created_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100) NULL,
    updated_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_payment_dist_emp_type_period UNIQUE (emp_no, earnings_type, earning_period),
    CONSTRAINT fk_payment_dist_emp_no FOREIGN KEY (emp_no) REFERENCES emp_master (emp_no) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_payment_dist_emp_no ON payment_distribution (emp_no);
CREATE INDEX IF NOT EXISTS idx_payment_dist_type_period ON payment_distribution (earnings_type, earning_period);
CREATE INDEX IF NOT EXISTS idx_payment_dist_paid_date ON payment_distribution (paid_date);