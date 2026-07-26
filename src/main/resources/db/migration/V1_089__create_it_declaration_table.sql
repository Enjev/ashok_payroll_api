CREATE TABLE emp_it_declaration (
    id                  BIGSERIAL PRIMARY KEY,
    emp_no              VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no),
    financial_year      VARCHAR(9) NOT NULL,
    section_80c         NUMERIC(12,2) DEFAULT 0 CHECK (section_80c >= 0),
    section_80c_detail  JSONB,
    section_80d         NUMERIC(12,2) DEFAULT 0 CHECK (section_80d >= 0),
    hra_rent_monthly    NUMERIC(12,2) DEFAULT 0 CHECK (hra_rent_monthly >= 0),
    landlord_pan        VARCHAR(10),
    home_loan_interest  NUMERIC(12,2) DEFAULT 0 CHECK (home_loan_interest >= 0),
    nps_80ccd           NUMERIC(12,2) DEFAULT 0 CHECK (nps_80ccd >= 0),
    other_deductions    NUMERIC(12,2) DEFAULT 0 CHECK (other_deductions >= 0),
    total_declared      NUMERIC(12,2) CHECK (total_declared >= 0),
    status              VARCHAR(20) DEFAULT 'DRAFT'
                          CHECK (status IN ('DRAFT','SUBMITTED','APPROVED','REJECTED')),
    submitted_at        TIMESTAMP,
    approved_by         VARCHAR(10) REFERENCES emp_master(emp_no),
    approved_at         TIMESTAMP,
    rejection_remarks   TEXT,
    created_by          VARCHAR(100),
    created_date_time   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by          VARCHAR(100),
    updated_date_time   TIMESTAMP,
    CONSTRAINT uq_it_declaration_emp_fy UNIQUE (emp_no, financial_year)
);

CREATE INDEX idx_it_decl_emp    ON emp_it_declaration(emp_no);
CREATE INDEX idx_it_decl_fy     ON emp_it_declaration(financial_year);
CREATE INDEX idx_it_decl_status ON emp_it_declaration(status);
