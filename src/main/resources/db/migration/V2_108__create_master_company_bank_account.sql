-- Flyway migration: Create Master Company Bank Account table
CREATE TABLE IF NOT EXISTS master_company_bank_account (
    bank_account_id SERIAL PRIMARY KEY,
    company_id INTEGER NOT NULL,
    bank_name VARCHAR(255) NOT NULL,
    ifsc_code VARCHAR(50) NOT NULL,
    account_number VARCHAR(100) NOT NULL,
    account_type VARCHAR(50) NOT NULL,
    account_purpose VARCHAR(255) NOT NULL,
    city VARCHAR(100) NOT NULL,
    status VARCHAR(50) NOT NULL DEFAULT 'Active',
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by VARCHAR(100) NULL,
    created_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    updated_by VARCHAR(100) NULL,
    updated_date_time TIMESTAMP WITHOUT TIME ZONE DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_company_bank_account_company FOREIGN KEY (company_id) REFERENCES master_company (company_id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_company_bank_account_company ON master_company_bank_account (company_id);
CREATE INDEX IF NOT EXISTS idx_company_bank_account_active ON master_company_bank_account (is_active);