CREATE TABLE emp_salary_revision (
    id                      BIGSERIAL PRIMARY KEY,
    emp_no                  VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no),
    revision_date           DATE NOT NULL,
    payout_month            VARCHAR(7) NOT NULL,
    revised_monthly_ctc     NUMERIC(15,2) NOT NULL CHECK (revised_monthly_ctc > 0),
    previous_monthly_ctc    NUMERIC(15,2) CHECK (previous_monthly_ctc >= 0),
    hike_pct                NUMERIC(6,2),
    remarks                 TEXT,
    assignment_id           BIGINT REFERENCES emp_salary_assignment(id),
    approved_by             VARCHAR(10) REFERENCES emp_master(emp_no),
    approved_at             TIMESTAMP,
    created_by              VARCHAR(100),
    created_date_time       TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by              VARCHAR(100),
    updated_date_time       TIMESTAMP
);

CREATE INDEX idx_sal_revision_emp       ON emp_salary_revision(emp_no);
CREATE INDEX idx_sal_revision_date      ON emp_salary_revision(revision_date);
CREATE INDEX idx_sal_revision_payout    ON emp_salary_revision(payout_month);
CREATE INDEX idx_sal_revision_assignment ON emp_salary_revision(assignment_id);

CREATE TABLE emp_salary_revision_aud (
    id                   BIGINT NOT NULL,
    rev                  INTEGER NOT NULL REFERENCES revinfo(rev),
    revtype              SMALLINT,
    emp_no               VARCHAR(10),
    revision_date        DATE,
    payout_month         VARCHAR(7),
    revised_monthly_ctc  NUMERIC(15,2),
    previous_monthly_ctc NUMERIC(15,2),
    hike_pct             NUMERIC(6,2),
    approved_by          VARCHAR(10),
    PRIMARY KEY (id, rev)
);
CREATE INDEX idx_sal_revision_aud_rev ON emp_salary_revision_aud(rev);
CREATE INDEX idx_sal_revision_aud_emp ON emp_salary_revision_aud(emp_no);
