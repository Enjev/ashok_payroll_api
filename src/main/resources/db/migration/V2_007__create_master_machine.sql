CREATE TABLE master_machine (
    machine_id SERIAL PRIMARY KEY,
    machine_name VARCHAR(100) NOT NULL,
    division_id INTEGER,
    department_id INTEGER,
    is_active INTEGER NOT NULL DEFAULT 1,
    created_by VARCHAR(50),
    created_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(50),
    updated_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_machine_div FOREIGN KEY (division_id) REFERENCES master_common_lookup (lookup_id),
    CONSTRAINT fk_machine_dept FOREIGN KEY (department_id) REFERENCES master_common_lookup (lookup_id)
);

CREATE TABLE master_machine_aud (
    machine_id INTEGER NOT NULL,
    rev INTEGER NOT NULL,
    revtype SMALLINT,
    machine_name VARCHAR(100),
    division_id INTEGER,
    department_id INTEGER,
    is_active INTEGER,
    PRIMARY KEY (machine_id, rev),
    CONSTRAINT fk_master_machine_aud_rev FOREIGN KEY (rev) REFERENCES revinfo (rev)
);
