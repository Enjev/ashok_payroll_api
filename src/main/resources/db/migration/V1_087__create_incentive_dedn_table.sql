CREATE TABLE emp_incentive_dedn (
    id                BIGSERIAL PRIMARY KEY,
    emp_no            VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no),
    variable_id       INTEGER NOT NULL REFERENCES master_variable(id),
    amount            NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    effective_date    DATE NOT NULL,
    pay_month         VARCHAR(7),
    remarks           VARCHAR(500),
    is_active         BOOLEAN DEFAULT TRUE,
    created_by        VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by        VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_incentive_emp        ON emp_incentive_dedn(emp_no);
CREATE INDEX idx_incentive_variable   ON emp_incentive_dedn(variable_id);
CREATE INDEX idx_incentive_pay_month  ON emp_incentive_dedn(pay_month);
CREATE INDEX idx_incentive_eff_date   ON emp_incentive_dedn(effective_date);
CREATE INDEX idx_incentive_active     ON emp_incentive_dedn(is_active);
