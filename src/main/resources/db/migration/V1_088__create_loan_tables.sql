CREATE TABLE emp_loan (
    id                  BIGSERIAL PRIMARY KEY,
    emp_no              VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no),
    loan_type_fk        INTEGER NOT NULL REFERENCES master_common_lookup(lookup_id),
    branch_id           INTEGER REFERENCES master_branch(branch_id),
    principal           NUMERIC(15,2) NOT NULL CHECK (principal > 0),
    sanctioned_date     DATE NOT NULL,
    total_installments  INTEGER NOT NULL CHECK (total_installments > 0),
    emi_amount          NUMERIC(12,2) NOT NULL CHECK (emi_amount > 0),
    interest_rate       NUMERIC(5,2) DEFAULT 0 CHECK (interest_rate >= 0),
    disbursed_date      DATE,
    outstanding_balance NUMERIC(15,2) CHECK (outstanding_balance >= 0),
    status              VARCHAR(20) DEFAULT 'ACTIVE'
                          CHECK (status IN ('ACTIVE','CLOSED','FORECLOSED')),
    sanction_remarks    TEXT,
    created_by          VARCHAR(100),
    created_date_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by          VARCHAR(100),
    updated_date_time   TIMESTAMP
);

CREATE INDEX idx_loan_emp     ON emp_loan(emp_no);
CREATE INDEX idx_loan_status  ON emp_loan(status);
CREATE INDEX idx_loan_branch  ON emp_loan(branch_id);
CREATE INDEX idx_loan_type    ON emp_loan(loan_type_fk);

CREATE TABLE emp_loan_repayment (
    id                BIGSERIAL PRIMARY KEY,
    loan_id           BIGINT NOT NULL REFERENCES emp_loan(id) ON DELETE CASCADE,
    pay_month         VARCHAR(7) NOT NULL,
    emi_amount        NUMERIC(12,2) NOT NULL CHECK (emi_amount >= 0),
    principal_paid    NUMERIC(12,2) CHECK (principal_paid >= 0),
    interest_paid     NUMERIC(12,2) CHECK (interest_paid >= 0),
    outstanding_after NUMERIC(15,2) CHECK (outstanding_after >= 0),
    status            VARCHAR(20) DEFAULT 'PENDING'
                        CHECK (status IN ('PENDING','DEDUCTED','WAIVED')),
    created_by        VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by        VARCHAR(100),
    updated_date_time TIMESTAMP,
    CONSTRAINT uq_loan_repayment_month UNIQUE (loan_id, pay_month)
);

CREATE INDEX idx_repayment_loan      ON emp_loan_repayment(loan_id);
CREATE INDEX idx_repayment_pay_month ON emp_loan_repayment(pay_month);
CREATE INDEX idx_repayment_status    ON emp_loan_repayment(status);
