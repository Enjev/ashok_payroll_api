-- Employee Core Tables

-- EMP_MASTER: Primary employee information
-- native_state_fk: references the employee's ancestral/origin state (not current address)
CREATE TABLE emp_master (
    emp_no VARCHAR(10) PRIMARY KEY,
    emp_name VARCHAR(100) NOT NULL,
    photo TEXT,
    gender VARCHAR(20) NOT NULL CHECK (gender IN ('Male', 'Female', 'Other')),
    dob DATE NOT NULL,
    marital_status VARCHAR(20) CHECK (marital_status IN ('Single', 'Married', 'Divorced', 'Widowed')),
    nationality_fk INTEGER REFERENCES master_common_lookup(lookup_id),
    native_state_fk INTEGER REFERENCES master_geo_tree(geo_id), -- Native (ancestral) state
    mother_tongue_fk INTEGER REFERENCES master_common_lookup(lookup_id),
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,
    CONSTRAINT emp_name_length CHECK (LENGTH(emp_name) >= 2),
    CONSTRAINT emp_age_check CHECK (dob <= CURRENT_DATE - INTERVAL '18 years')
);

CREATE INDEX idx_emp_master_name ON emp_master(emp_name);
CREATE INDEX idx_emp_master_dob ON emp_master(dob);

-- EMP_FITNESS_DETAIL: Health and physical attributes
CREATE TABLE emp_fitness_detail (
    id SERIAL PRIMARY KEY,
    emp_no VARCHAR(10) NOT NULL UNIQUE REFERENCES emp_master(emp_no) ON DELETE CASCADE,
    blood_group_fk INTEGER REFERENCES master_common_lookup(lookup_id),
    height VARCHAR(10),
    weight VARCHAR(10),
    id_mark_1 VARCHAR(255),
    id_mark_2 VARCHAR(255),
    physical_challenge BOOLEAN DEFAULT FALSE,
    handicap_cat_fk INTEGER REFERENCES master_common_lookup(lookup_id),
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

-- EMP_CONTACT_DETAIL: Address and communication details
-- geo_id: references the employee's current address state or country (node_type in master_geo_tree)
CREATE TABLE emp_contact_detail (
    id SERIAL PRIMARY KEY,
    emp_no VARCHAR(10) NOT NULL UNIQUE REFERENCES emp_master(emp_no) ON DELETE CASCADE,
    mobile_no VARCHAR(10) NOT NULL,
    res_mobile_no VARCHAR(15),
    email_id VARCHAR(255) NOT NULL UNIQUE,
    address_text TEXT,
    geo_id INTEGER REFERENCES master_geo_tree(geo_id), -- Current address state/country
    pincode INTEGER,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,
    CONSTRAINT mobile_format CHECK (mobile_no ~ '^[6-9][0-9]{9}$'),
    CONSTRAINT email_format CHECK (email_id ~* '^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$')
);

CREATE INDEX idx_contact_email ON emp_contact_detail(email_id);
CREATE INDEX idx_contact_mobile ON emp_contact_detail(mobile_no);

-- EMP_KYC_DETAIL: Identity documents
CREATE TABLE emp_kyc_detail (
    id SERIAL PRIMARY KEY,
    emp_no VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no) ON DELETE CASCADE,
    kyc_type_fk INTEGER NOT NULL REFERENCES master_common_lookup(lookup_id),
    name_in_kyc VARCHAR(100) NOT NULL,
    kyc_no VARCHAR(50) NOT NULL,
    expiry_date DATE,
    attachment TEXT,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,
    CONSTRAINT unique_emp_kyc_type UNIQUE (emp_no, kyc_type_fk)
);

CREATE INDEX idx_kyc_emp_no ON emp_kyc_detail(emp_no);

-- EMP_JOB_DETAIL: Employment specifics
CREATE TABLE emp_job_detail (
    id SERIAL PRIMARY KEY,
    emp_no VARCHAR(10) NOT NULL UNIQUE REFERENCES emp_master(emp_no) ON DELETE CASCADE,
    date_of_joining DATE NOT NULL,
    category_fk INTEGER REFERENCES master_common_lookup(lookup_id),
    division_fk INTEGER REFERENCES master_common_lookup(lookup_id),
    department_fk INTEGER REFERENCES master_common_lookup(lookup_id),
    designation_fk INTEGER REFERENCES master_common_lookup(lookup_id),
    reports_no VARCHAR(10) REFERENCES emp_master(emp_no),
    week_off_day VARCHAR(20),
    branch_id INTEGER REFERENCES master_branch(branch_id),
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,
    CONSTRAINT doj_not_future CHECK (date_of_joining <= CURRENT_DATE)
);

CREATE INDEX idx_job_emp_no ON emp_job_detail(emp_no);
CREATE INDEX idx_job_department ON emp_job_detail(department_fk);
CREATE INDEX idx_job_reports_to ON emp_job_detail(reports_no);
CREATE INDEX idx_job_branch ON emp_job_detail(branch_id);

-- EMP_EDUCATION_DETAIL: Academic qualifications
CREATE TABLE emp_education_detail (
    id SERIAL PRIMARY KEY,
    emp_no VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no) ON DELETE CASCADE,
    qualification_fk INTEGER NOT NULL REFERENCES master_common_lookup(lookup_id),
    clg_department INTEGER REFERENCES master_common_lookup(lookup_id),
    institute_node_fk INTEGER REFERENCES master_edu_tree(edu_node_id),
    score INTEGER,
    year_pass INTEGER,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_education_emp_no ON emp_education_detail(emp_no);

-- EMP_EXPERIENCE_DETAIL: Previous work history
CREATE TABLE emp_experience_detail (
    id SERIAL PRIMARY KEY,
    emp_no VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no) ON DELETE CASCADE,
    exp_designation_fk INTEGER REFERENCES master_common_lookup(lookup_id),
    company_fk INTEGER REFERENCES master_common_lookup(lookup_id),
    responsibility TEXT,
    period VARCHAR(50),
    salary VARCHAR(20),
    speciality_skill TEXT,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

CREATE INDEX idx_experience_emp_no ON emp_experience_detail(emp_no);

-- EMP_BANK_DETAIL: Salary account information
CREATE TABLE emp_bank_detail (
    id SERIAL PRIMARY KEY,
    emp_no VARCHAR(10) NOT NULL UNIQUE REFERENCES emp_master(emp_no) ON DELETE CASCADE,
    bank_registry_fk INTEGER NOT NULL REFERENCES master_fin_registry(registry_id),
    name_in_bank VARCHAR(100) NOT NULL,
    ac_no VARCHAR(18) NOT NULL,
    status VARCHAR(20) DEFAULT 'Operative' CHECK (status IN ('Operative', 'In-operative')),
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,
    CONSTRAINT ac_no_length CHECK (LENGTH(ac_no) BETWEEN 9 AND 18)
);

CREATE INDEX idx_bank_emp_no ON emp_bank_detail(emp_no);
CREATE INDEX idx_bank_ac_no ON emp_bank_detail(ac_no);

-- EMP_BENEFIT_DETAIL: PF, ESI, and other benefits configuration
CREATE TABLE emp_benefit_detail (
    id SERIAL PRIMARY KEY,
    emp_no VARCHAR(10) NOT NULL UNIQUE REFERENCES emp_master(emp_no) ON DELETE CASCADE,
    is_pf BOOLEAN DEFAULT FALSE,
    is_esi BOOLEAN DEFAULT FALSE,
    vol_pf_pct DECIMAL(5,2) DEFAULT 0.0,
    is_travel BOOLEAN DEFAULT FALSE,
    is_food BOOLEAN DEFAULT FALSE,
    is_residence BOOLEAN DEFAULT FALSE,
    pf_no VARCHAR(50),
    uan_no VARCHAR(50),
    esi_no VARCHAR(50),
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,
    CONSTRAINT vol_pf_range CHECK (vol_pf_pct >= 0 AND vol_pf_pct <= 12),
    CONSTRAINT pf_mandatory CHECK ((is_pf = FALSE) OR (is_pf = TRUE AND pf_no IS NOT NULL AND uan_no IS NOT NULL)),
    CONSTRAINT esi_mandatory CHECK ((is_esi = FALSE) OR (is_esi = TRUE AND esi_no IS NOT NULL))
);

CREATE INDEX idx_benefit_emp_no ON emp_benefit_detail(emp_no);

-- EMP_FAMILY_DETAIL: Dependent and nominee information
CREATE TABLE emp_family_detail (
    id SERIAL PRIMARY KEY,
    emp_no VARCHAR(10) NOT NULL REFERENCES emp_master(emp_no) ON DELETE CASCADE,
    relation_name VARCHAR(100) NOT NULL,
    relation_type_fk INTEGER NOT NULL REFERENCES master_common_lookup(lookup_id),
    dob DATE,
    heirship_status BOOLEAN DEFAULT FALSE,
    heirship_pct DECIMAL(5,2) DEFAULT 0.0,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,
    CONSTRAINT heirship_pct_range CHECK (heirship_pct >= 0 AND heirship_pct <= 100)
);

CREATE INDEX idx_family_emp_no ON emp_family_detail(emp_no);

