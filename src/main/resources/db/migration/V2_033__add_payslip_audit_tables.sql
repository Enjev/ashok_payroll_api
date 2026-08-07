-- Phase 2 Audit: Payslip audit tables
-- Adds Envers change-history tracking for emp_payslip and emp_payslip_line.
-- revinfo table already exists from V1_035.

CREATE TABLE IF NOT EXISTS emp_payslip_aud (
    id               BIGINT       NOT NULL,
    rev              INTEGER      NOT NULL,
    revtype          SMALLINT,
    emp_no           VARCHAR(10),
    payroll_run_id   BIGINT,
    pay_month        VARCHAR(7),
    working_days     INTEGER,
    lop_days         NUMERIC(5, 2),
    paid_days        NUMERIC(5, 2),
    gross_earnings   NUMERIC(15, 2),
    total_deductions NUMERIC(15, 2),
    net_pay          NUMERIC(15, 2),
    tds_deducted     NUMERIC(12, 2),
    pf_employee      NUMERIC(12, 2),
    pf_employer      NUMERIC(12, 2),
    esi_employee     NUMERIC(12, 2),
    esi_employer     NUMERIC(12, 2),
    pdf_url          TEXT,
    status           VARCHAR(20),
    generated_at     TIMESTAMP,
    published_by     VARCHAR(10),
    published_at     TIMESTAMP,
    PRIMARY KEY (id, rev),
    FOREIGN KEY (rev) REFERENCES revinfo(rev)
);

CREATE TABLE IF NOT EXISTS emp_payslip_line_aud (
    id            BIGINT       NOT NULL,
    rev           INTEGER      NOT NULL,
    revtype       SMALLINT,
    payslip_id    BIGINT,
    variable_id   BIGINT,
    variable_name VARCHAR(100),
    line_type     VARCHAR(10),
    amount        NUMERIC(12, 2),
    PRIMARY KEY (id, rev),
    FOREIGN KEY (rev) REFERENCES revinfo(rev)
);

CREATE INDEX IF NOT EXISTS idx_payslip_aud_rev    ON emp_payslip_aud(rev);
CREATE INDEX IF NOT EXISTS idx_payslip_aud_emp    ON emp_payslip_aud(emp_no);
CREATE INDEX IF NOT EXISTS idx_payslip_aud_month  ON emp_payslip_aud(pay_month);
CREATE INDEX IF NOT EXISTS idx_payslip_line_aud_rev ON emp_payslip_line_aud(rev);
CREATE INDEX IF NOT EXISTS idx_payslip_line_aud_payslip ON emp_payslip_line_aud(payslip_id);
