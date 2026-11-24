-- Earned Leave ledger: imported opening values, one row per employee per finalized month,
-- and the encashment grants that land on the payslip.
-- Replaces the yearly emp_earned_leave_calculation flow (that table is left in place, unused).

CREATE TABLE IF NOT EXISTS emp_el_opening (
    id                      BIGSERIAL PRIMARY KEY,
    emp_no                  VARCHAR(50)    NOT NULL,
    as_of_month             VARCHAR(7)     NOT NULL,                 -- 'YYYY-MM', last month taken from the old system
    opening_worked_days     DECIMAL(8, 2)  NOT NULL DEFAULT 0,       -- cumulative worked days from DOJ to the cutover
    opening_remaining_days  DECIMAL(8, 2)  NOT NULL DEFAULT 0,       -- carry below 20
    opening_el_balance      DECIMAL(8, 2)  NOT NULL DEFAULT 0,       -- whole EL days available
    remarks                 VARCHAR(500),
    created_by              VARCHAR(100),
    created_date_time       TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_by              VARCHAR(100),
    updated_date_time       TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_el_opening_emp UNIQUE (emp_no),
    CONSTRAINT fk_el_opening_emp FOREIGN KEY (emp_no) REFERENCES emp_master (emp_no) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS emp_el_ledger (
    id                       BIGSERIAL PRIMARY KEY,
    emp_no                   VARCHAR(50)    NOT NULL,
    ledger_year              INT            NOT NULL,
    ledger_month             INT            NOT NULL,
    monthly_summary_id       BIGINT,
    opening_cum_worked_days  DECIMAL(8, 2)  NOT NULL DEFAULT 0,
    month_worked_days        DECIMAL(8, 2)  NOT NULL DEFAULT 0,
    closing_cum_worked_days  DECIMAL(8, 2)  NOT NULL DEFAULT 0,
    opening_remaining_days   DECIMAL(8, 2)  NOT NULL DEFAULT 0,
    earned_el_days           DECIMAL(8, 2)  NOT NULL DEFAULT 0,
    closing_remaining_days   DECIMAL(8, 2)  NOT NULL DEFAULT 0,
    opening_balance          DECIMAL(8, 2)  NOT NULL DEFAULT 0,
    encashed_days            DECIMAL(8, 2)  NOT NULL DEFAULT 0,
    closing_balance          DECIMAL(8, 2)  NOT NULL DEFAULT 0,
    is_eligible              BOOLEAN        NOT NULL DEFAULT FALSE,
    became_eligible          BOOLEAN        NOT NULL DEFAULT FALSE,
    created_by               VARCHAR(100),
    created_date_time        TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_by               VARCHAR(100),
    updated_date_time        TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_el_ledger_emp_ym UNIQUE (emp_no, ledger_year, ledger_month),
    CONSTRAINT fk_el_ledger_emp FOREIGN KEY (emp_no) REFERENCES emp_master (emp_no) ON DELETE CASCADE,
    CONSTRAINT fk_el_ledger_summary FOREIGN KEY (monthly_summary_id)
        REFERENCES emp_attend_monthly_summary (monthly_summary_id) ON DELETE SET NULL
);
CREATE INDEX IF NOT EXISTS idx_el_ledger_ym ON emp_el_ledger (ledger_year, ledger_month);

CREATE TABLE IF NOT EXISTS emp_el_encashment (
    id                     BIGSERIAL PRIMARY KEY,
    emp_no                 VARCHAR(50)    NOT NULL,
    pay_month              VARCHAR(7)     NOT NULL,                  -- 'YYYY-MM'
    days                   DECIMAL(8, 2)  NOT NULL,
    rate_per_day           DECIMAL(15, 2) NOT NULL DEFAULT 0,
    amount                 DECIMAL(15, 2) NOT NULL DEFAULT 0,
    status                 VARCHAR(20)    NOT NULL DEFAULT 'PENDING', -- PENDING | PAID | CANCELLED
    payroll_run_entry_id   BIGINT,
    remarks                VARCHAR(500),
    granted_by             VARCHAR(100),
    created_by             VARCHAR(100),
    created_date_time      TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_by             VARCHAR(100),
    updated_date_time      TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_el_encash_emp FOREIGN KEY (emp_no) REFERENCES emp_master (emp_no) ON DELETE CASCADE,
    CONSTRAINT ck_el_encash_days CHECK (days > 0)
);
CREATE INDEX IF NOT EXISTS idx_el_encash_emp_month ON emp_el_encashment (emp_no, pay_month);
CREATE INDEX IF NOT EXISTS idx_el_encash_month_status ON emp_el_encashment (pay_month, status);
-- one live grant per employee per month; edit it instead of stacking a second one
CREATE UNIQUE INDEX IF NOT EXISTS uq_el_encash_live
    ON emp_el_encashment (emp_no, pay_month) WHERE status <> 'CANCELLED';

ALTER TABLE payroll_run_entry
    ADD COLUMN IF NOT EXISTS el_encashed_days DECIMAL(8, 2),
    ADD COLUMN IF NOT EXISTS el_balance_days  DECIMAL(8, 2),
    ADD COLUMN IF NOT EXISTS el_eligible      BOOLEAN;

ALTER TABLE emp_payslip
    ADD COLUMN IF NOT EXISTS el_encashed_days DECIMAL(8, 2),
    ADD COLUMN IF NOT EXISTS el_balance_days  DECIMAL(8, 2),
    ADD COLUMN IF NOT EXISTS el_eligible      BOOLEAN;
