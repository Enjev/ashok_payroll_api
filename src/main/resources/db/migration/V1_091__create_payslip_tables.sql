CREATE TABLE emp_payslip (
    id                  BIGSERIAL PRIMARY KEY,
    emp_no              VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no),
    pay_month           VARCHAR(7) NOT NULL,
    working_days        INTEGER,
    lop_days            NUMERIC(5,2) DEFAULT 0,
    paid_days           NUMERIC(5,2),
    gross_earnings      NUMERIC(15,2),
    total_deductions    NUMERIC(15,2),
    net_pay             NUMERIC(15,2),
    tds_deducted        NUMERIC(12,2) DEFAULT 0,
    pf_employee         NUMERIC(12,2) DEFAULT 0,
    pf_employer         NUMERIC(12,2) DEFAULT 0,
    esi_employee        NUMERIC(12,2) DEFAULT 0,
    esi_employer        NUMERIC(12,2) DEFAULT 0,
    pdf_url             TEXT,
    status              VARCHAR(20) DEFAULT 'DRAFT'
                          CHECK (status IN ('DRAFT','PUBLISHED','LOCKED')),
    generated_at        TIMESTAMP,
    published_by        VARCHAR(10) REFERENCES emp_master(emp_no),
    published_at        TIMESTAMP,
    created_by          VARCHAR(100),
    created_date_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by          VARCHAR(100),
    updated_date_time   TIMESTAMP,
    CONSTRAINT uq_payslip_emp_month UNIQUE (emp_no, pay_month)
);

CREATE INDEX idx_payslip_emp        ON emp_payslip(emp_no);
CREATE INDEX idx_payslip_pay_month  ON emp_payslip(pay_month);
CREATE INDEX idx_payslip_status     ON emp_payslip(status);

CREATE TABLE emp_payslip_line (
    id                BIGSERIAL PRIMARY KEY,
    payslip_id        BIGINT NOT NULL REFERENCES emp_payslip(id) ON DELETE CASCADE,
    variable_id       INTEGER REFERENCES master_variable(id),
    variable_name     VARCHAR(255) NOT NULL,
    line_type         VARCHAR(10) NOT NULL CHECK (line_type IN ('EARNING','DEDUCTION')),
    amount            NUMERIC(12,2) NOT NULL,
    created_by        VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by        VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_payslip_line_payslip  ON emp_payslip_line(payslip_id);
CREATE INDEX idx_payslip_line_variable ON emp_payslip_line(variable_id);
