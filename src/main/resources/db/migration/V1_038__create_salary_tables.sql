-- Create missing salary-related master tables

-- MASTER_VARIABLE: Salary components (basic, HRA, deductions, etc.)
CREATE TABLE IF NOT EXISTS master_variable (
    id SERIAL PRIMARY KEY,
    variable_name VARCHAR(255),
    type INTEGER COMMENT '0=Salary, 1=Incentive, 2=Deduction',
    pf BOOLEAN,
    esi BOOLEAN,
    bonus BOOLEAN,
    el BOOLEAN,
    gratuity BOOLEAN,
    ot BOOLEAN,
    status INTEGER,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

-- MASTER_SALARY_CATEGORY: Salary categories with salary type lookup
CREATE TABLE IF NOT EXISTS master_salary_category (
    id SERIAL PRIMARY KEY,
    category_name VARCHAR(100) NOT NULL,
    salary_type VARCHAR(255),
    working_hours NUMERIC(5, 2),
    status INTEGER,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP
);

-- MASTER_SALARY_STRUCTURE: Salary structure components linking category to variables
CREATE TABLE IF NOT EXISTS master_salary_structure (
    id SERIAL PRIMARY KEY,
    salary_category_id INTEGER NOT NULL,
    variable_id INTEGER NOT NULL,
    value NUMERIC(10, 2) NOT NULL,
    created_by VARCHAR(100),
    created_date_time TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100),
    updated_date_time TIMESTAMP,
    CONSTRAINT fk_salary_struct_category FOREIGN KEY (salary_category_id) REFERENCES master_salary_category(id),
    CONSTRAINT fk_salary_struct_variable FOREIGN KEY (variable_id) REFERENCES master_variable(id)
);

-- Create indexes if they don't exist
CREATE INDEX IF NOT EXISTS idx_variable_name ON master_variable(variable_name);
CREATE INDEX IF NOT EXISTS idx_variable_type ON master_variable(type);
CREATE INDEX IF NOT EXISTS idx_variable_status ON master_variable(status);

CREATE INDEX IF NOT EXISTS idx_salary_cat_name ON master_salary_category(category_name);
CREATE INDEX IF NOT EXISTS idx_salary_cat_status ON master_salary_category(status);

CREATE INDEX IF NOT EXISTS idx_salary_struct_category ON master_salary_structure(salary_category_id);
CREATE INDEX IF NOT EXISTS idx_salary_struct_variable ON master_salary_structure(variable_id);
