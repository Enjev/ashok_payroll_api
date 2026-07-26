-- TAMS: Create Company and Branch Master Tables

-- MASTER_COMPANY: Company master data
CREATE TABLE master_company (
    company_id SERIAL PRIMARY KEY,
    company_code VARCHAR(20) NOT NULL UNIQUE,
    company_name VARCHAR(255) NOT NULL,
    company_reg_no VARCHAR(50),
    gst_no VARCHAR(20),
    pan_no VARCHAR(10),
    cin_no VARCHAR(25),
    pf_reg_no VARCHAR(50),
    esi_reg_no VARCHAR(50),
    eb_service_no VARCHAR(50),
    logo TEXT,
    website VARCHAR(255),
    email VARCHAR(255),
    phone VARCHAR(20),
    is_active BOOLEAN DEFAULT TRUE NOT NULL,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_company_code ON master_company(company_code);
CREATE INDEX idx_company_active ON master_company(is_active);

-- MASTER_BRANCH: Branch/Office locations
CREATE TABLE master_branch (
    branch_id SERIAL PRIMARY KEY,
    company_id INTEGER NOT NULL REFERENCES master_company(company_id),
    branch_code VARCHAR(20) NOT NULL UNIQUE,
    branch_name VARCHAR(255) NOT NULL,
    address TEXT,
    geo_id INTEGER REFERENCES master_geo_tree(geo_id),
    phone VARCHAR(20),
    email VARCHAR(255),
    is_head_office BOOLEAN DEFAULT FALSE NOT NULL,
    is_active BOOLEAN DEFAULT TRUE NOT NULL,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_branch_code ON master_branch(branch_code);
CREATE INDEX idx_branch_company ON master_branch(company_id);
CREATE INDEX idx_branch_active ON master_branch(is_active);

