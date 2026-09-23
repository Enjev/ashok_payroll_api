-- Flyway migration: Add Company and Bank details to payment_distribution table
ALTER TABLE payment_distribution
    ADD COLUMN IF NOT EXISTS company_id BIGINT NULL,
    ADD COLUMN IF NOT EXISTS company_name VARCHAR(255) NULL,
    ADD COLUMN IF NOT EXISTS company_bank_account_id BIGINT NULL,
    ADD COLUMN IF NOT EXISTS company_bank_name VARCHAR(255) NULL,
    ADD COLUMN IF NOT EXISTS company_bank_ac_no VARCHAR(50) NULL,
    ADD COLUMN IF NOT EXISTS company_bank_ifsc VARCHAR(20) NULL;

CREATE INDEX IF NOT EXISTS idx_payment_dist_company_id ON payment_distribution (company_id);
CREATE INDEX IF NOT EXISTS idx_payment_dist_company_bank_acc ON payment_distribution (company_bank_account_id);
