CREATE TABLE emp_poi (
    id                BIGSERIAL PRIMARY KEY,
    emp_no            VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no),
    financial_year    VARCHAR(9) NOT NULL,
    declaration_id    BIGINT REFERENCES emp_it_declaration(id),
    section           VARCHAR(20) NOT NULL,
    doc_type_fk       INTEGER REFERENCES master_common_lookup(lookup_id),
    amount_claimed    NUMERIC(12,2) CHECK (amount_claimed >= 0),
    file_url          TEXT,
    remarks           TEXT,
    status            VARCHAR(20) DEFAULT 'PENDING'
                        CHECK (status IN ('PENDING','VERIFIED','REJECTED')),
    verified_by       VARCHAR(10) REFERENCES emp_master(emp_no),
    verified_at       TIMESTAMP,
    rejection_remarks TEXT,
    created_by        VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by        VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_poi_emp    ON emp_poi(emp_no);
CREATE INDEX idx_poi_fy     ON emp_poi(financial_year);
CREATE INDEX idx_poi_status ON emp_poi(status);
CREATE INDEX idx_poi_decl   ON emp_poi(declaration_id);
