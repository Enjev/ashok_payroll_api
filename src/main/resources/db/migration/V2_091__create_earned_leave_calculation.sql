-- Flyway migration: Create Earned Leave (EL) Calculation table
CREATE TABLE IF NOT EXISTS emp_earned_leave_calculation (
    id BIGSERIAL PRIMARY KEY,
    emp_no VARCHAR(50) NOT NULL,
    calculation_year INT NOT NULL,
    total_working_days DECIMAL(8, 2) NOT NULL DEFAULT 0.00,
    calendar_year_working_days DECIMAL(8, 2) NOT NULL DEFAULT 0.00,
    eligible_months_count INT NOT NULL DEFAULT 0,
    opening_remaining_days DECIMAL(8, 2) NOT NULL DEFAULT 0.00,
    total_eligible_days DECIMAL(8, 2) NOT NULL DEFAULT 0.00,
    el_days DECIMAL(8, 2) NOT NULL DEFAULT 0.00,
    remaining_days DECIMAL(8, 2) NOT NULL DEFAULT 0.00,
    el_taken_days DECIMAL(8, 2) NOT NULL DEFAULT 0.00,
    el_available_days DECIMAL(8, 2) NOT NULL DEFAULT 0.00,
    el_paid_days DECIMAL(8, 2) NOT NULL DEFAULT 0.00,
    el_balance_days DECIMAL(8, 2) NOT NULL DEFAULT 0.00,
    salary_rate DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    el_paid_amount DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    is_manually_edited BOOLEAN DEFAULT FALSE,
    remarks VARCHAR(500) NULL,
    created_by VARCHAR(100) NULL,
    created_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100) NULL,
    updated_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_el_calc_emp_year UNIQUE (emp_no, calculation_year),
    CONSTRAINT fk_el_calc_emp_no FOREIGN KEY (emp_no) REFERENCES emp_master (emp_no) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_el_calc_year ON emp_earned_leave_calculation (calculation_year);
CREATE INDEX IF NOT EXISTS idx_el_calc_emp_no ON emp_earned_leave_calculation (emp_no);

