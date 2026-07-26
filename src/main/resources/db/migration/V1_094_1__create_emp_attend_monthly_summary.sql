-- Monthly attendance rollup for payroll input
CREATE TABLE emp_attend_monthly_summary (
    monthly_summary_id BIGSERIAL PRIMARY KEY,
    emp_no             VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no),
    branch_id          INTEGER NOT NULL REFERENCES master_branch(branch_id),
    summary_year       INTEGER NOT NULL,
    summary_month      INTEGER NOT NULL CHECK (summary_month BETWEEN 1 AND 12),
    total_working_days INTEGER,
    present_days       NUMERIC(8,2) DEFAULT 0,
    absent_days        NUMERIC(8,2) DEFAULT 0,
    leave_days         NUMERIC(8,2) DEFAULT 0,
    holiday_days       INTEGER DEFAULT 0,
    week_off_days      INTEGER DEFAULT 0,
    on_duty_days       NUMERIC(8,2) DEFAULT 0,
    half_day_count     INTEGER DEFAULT 0,
    total_work_hours   NUMERIC(12,2) DEFAULT 0,
    lop_days           NUMERIC(8,2) DEFAULT 0,
    status             VARCHAR(20) DEFAULT 'DRAFT' NOT NULL
        CHECK (status IN ('DRAFT', 'FINALIZED')),
    created_by         VARCHAR(100),
    created_date_time  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by         VARCHAR(100),
    updated_date_time  TIMESTAMP,
    CONSTRAINT uk_monthly_summary_emp_ym UNIQUE (emp_no, summary_year, summary_month)
);

CREATE INDEX idx_monthly_summary_emp ON emp_attend_monthly_summary(emp_no);
CREATE INDEX idx_monthly_summary_ym ON emp_attend_monthly_summary(summary_year, summary_month);
CREATE INDEX idx_monthly_summary_status ON emp_attend_monthly_summary(status);
