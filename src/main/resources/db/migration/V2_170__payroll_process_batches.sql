-- Guided payroll process: a "batch" is the group of employees taken through the monthly steps
-- together (a division, a department, a branch, or a hand-picked set) and ends in one payroll run.
--
-- This sits ABOVE the existing payroll_run tables and changes none of them: runs created before the
-- process existed simply have no batch and keep showing in Payroll History exactly as before.

CREATE TABLE IF NOT EXISTS payroll_batch (
    id                  BIGSERIAL PRIMARY KEY,
    pay_month           VARCHAR(7)   NOT NULL,                       -- 'YYYY-MM'
    name                VARCHAR(150) NOT NULL,
    scope_type          VARCHAR(20)  NOT NULL,                       -- BRANCH | DIVISION | DEPARTMENT | EMPLOYEES | MIXED
    scope_desc          VARCHAR(500),
    status              VARCHAR(20)  NOT NULL DEFAULT 'OPEN',        -- OPEN | RUN_CREATED | CLOSED | CANCELLED
    payroll_run_id      BIGINT REFERENCES payroll_run (id),
    version             BIGINT       NOT NULL DEFAULT 0,
    closed_by           VARCHAR(100),
    closed_at           TIMESTAMP WITHOUT TIME ZONE,
    created_by          VARCHAR(100),
    created_date_time   TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_by          VARCHAR(100),
    updated_date_time   TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_payroll_batch_status CHECK (status IN ('OPEN', 'RUN_CREATED', 'CLOSED', 'CANCELLED'))
);
CREATE INDEX IF NOT EXISTS idx_payroll_batch_month ON payroll_batch (pay_month);

CREATE TABLE IF NOT EXISTS payroll_batch_member (
    id                  BIGSERIAL PRIMARY KEY,
    batch_id            BIGINT      NOT NULL REFERENCES payroll_batch (id) ON DELETE CASCADE,
    pay_month           VARCHAR(7)  NOT NULL,                        -- copied from the batch so it can be indexed
    emp_no              VARCHAR(10) NOT NULL REFERENCES emp_master (emp_no),
    state               VARCHAR(10) NOT NULL DEFAULT 'IN',           -- IN | HELD | RELEASED
    hold_reason         VARCHAR(300),
    held_by             VARCHAR(100),
    held_at             TIMESTAMP WITHOUT TIME ZONE,
    created_by          VARCHAR(100),
    created_date_time   TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_by          VARCHAR(100),
    updated_date_time   TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_payroll_batch_member UNIQUE (batch_id, emp_no),
    CONSTRAINT chk_payroll_batch_member_state CHECK (state IN ('IN', 'HELD', 'RELEASED'))
);
-- An employee is in at most one live batch per month. HELD / RELEASED members are out of the way.
CREATE UNIQUE INDEX IF NOT EXISTS uk_payroll_batch_member_live
    ON payroll_batch_member (pay_month, emp_no) WHERE state = 'IN';

-- Manual steps (the ones with no system data to read the answer from): recorded when someone
-- confirms them or marks them not applicable.
CREATE TABLE IF NOT EXISTS payroll_batch_step (
    id                  BIGSERIAL PRIMARY KEY,
    batch_id            BIGINT      NOT NULL REFERENCES payroll_batch (id) ON DELETE CASCADE,
    step_key            VARCHAR(40) NOT NULL,
    status              VARCHAR(20) NOT NULL,                        -- DONE | NOT_APPLICABLE
    remark              VARCHAR(500),
    completed_by        VARCHAR(100),
    completed_at        TIMESTAMP WITHOUT TIME ZONE,
    CONSTRAINT uk_payroll_batch_step UNIQUE (batch_id, step_key),
    CONSTRAINT chk_payroll_batch_step_status CHECK (status IN ('DONE', 'NOT_APPLICABLE'))
);

-- Who did what, when. Append-only.
CREATE TABLE IF NOT EXISTS payroll_batch_event (
    id                  BIGSERIAL PRIMARY KEY,
    batch_id            BIGINT      NOT NULL REFERENCES payroll_batch (id) ON DELETE CASCADE,
    step_key            VARCHAR(40),
    action              VARCHAR(40) NOT NULL,
    detail              TEXT,
    actor               VARCHAR(100),
    created_at          TIMESTAMP WITHOUT TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_payroll_batch_event_batch ON payroll_batch_event (batch_id, created_at);
