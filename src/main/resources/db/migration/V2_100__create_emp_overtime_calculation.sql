-- Flyway migration: Create Employee Overtime Payment Calculation table
CREATE TABLE IF NOT EXISTS emp_overtime_calculation (
    id BIGSERIAL PRIMARY KEY,
    emp_no VARCHAR(50) NOT NULL,
    company_id INT NOT NULL,
    calculation_year INT NOT NULL,
    calculation_month INT NOT NULL,
    salary_category_id INT NULL,
    salary_category_name VARCHAR(100) NULL,
    salary_type VARCHAR(50) NULL,
    base_salary DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    daily_salary DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    working_hours_per_day DECIMAL(5, 2) NOT NULL DEFAULT 8.00,
    hourly_salary DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    overtime_minutes INT NOT NULL DEFAULT 0,
    overtime_hours DECIMAL(8, 2) NOT NULL DEFAULT 0.00,
    rate_multiplier VARCHAR(10) NOT NULL DEFAULT '1X',
    multiplier_value DECIMAL(3, 1) NOT NULL DEFAULT 1.0,
    overtime_amount DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    paid_amount DECIMAL(15, 2) NOT NULL DEFAULT 0.00,
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING',
    is_saved BOOLEAN NOT NULL DEFAULT FALSE,
    calculation_date TIMESTAMP WITHOUT TIME ZONE NULL,
    remarks VARCHAR(500) NULL,
    created_by VARCHAR(100) NULL,
    created_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100) NULL,
    updated_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_emp_ot_calc_emp_year_month UNIQUE (emp_no, calculation_year, calculation_month),
    CONSTRAINT fk_emp_ot_calc_emp_no FOREIGN KEY (emp_no) REFERENCES emp_master (emp_no) ON DELETE CASCADE,
    CONSTRAINT fk_emp_ot_calc_company FOREIGN KEY (company_id) REFERENCES master_company (company_id) ON DELETE RESTRICT,
    CONSTRAINT fk_emp_ot_calc_category FOREIGN KEY (salary_category_id) REFERENCES master_salary_category (id) ON DELETE SET NULL
);

CREATE INDEX IF NOT EXISTS idx_emp_ot_calc_comp_ym ON emp_overtime_calculation (company_id, calculation_year, calculation_month);
CREATE INDEX IF NOT EXISTS idx_emp_ot_calc_emp_no ON emp_overtime_calculation (emp_no);
CREATE INDEX IF NOT EXISTS idx_emp_ot_calc_status ON emp_overtime_calculation (status);