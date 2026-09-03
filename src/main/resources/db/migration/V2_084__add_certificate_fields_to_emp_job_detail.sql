-- Migration: Add certificate fields to emp_job_detail and emp_job_detail_aud
-- Purpose: Track work certificates for minor employees (< 18 years old)

ALTER TABLE emp_job_detail
    ADD COLUMN IF NOT EXISTS certificate_number VARCHAR(100),
    ADD COLUMN IF NOT EXISTS certificate_upload_url VARCHAR(1000),
    ADD COLUMN IF NOT EXISTS certificate_date DATE,
    ADD COLUMN IF NOT EXISTS certificate_validity_days INTEGER,
    ADD COLUMN IF NOT EXISTS certificate_expiry_date DATE,
    ADD COLUMN IF NOT EXISTS certificate_status VARCHAR(20);

ALTER TABLE emp_job_detail_aud
    ADD COLUMN IF NOT EXISTS certificate_number VARCHAR(100),
    ADD COLUMN IF NOT EXISTS certificate_upload_url VARCHAR(1000),
    ADD COLUMN IF NOT EXISTS certificate_date DATE,
    ADD COLUMN IF NOT EXISTS certificate_validity_days INTEGER,
    ADD COLUMN IF NOT EXISTS certificate_expiry_date DATE,
    ADD COLUMN IF NOT EXISTS certificate_status VARCHAR(20);
