-- =====================================================
-- Migration: V1_072__relax_validation_for_drafts.sql
-- Description: Relax NOT NULL and CHECK constraints to allow draft employee saves
-- Date: 2026-02-23
-- =====================================================

-- 1. EMP_MASTER - allow null dob/gender for draft saves
ALTER TABLE emp_master ALTER COLUMN gender DROP NOT NULL;
ALTER TABLE emp_master ALTER COLUMN dob DROP NOT NULL;

-- Drop age check constraint (fails when dob is null)
ALTER TABLE emp_master DROP CONSTRAINT IF EXISTS emp_age_check;
ALTER TABLE emp_master DROP CONSTRAINT IF EXISTS emp_name_length;

-- Also relax first_name length constraint (drafts may have very short names)
ALTER TABLE emp_master DROP CONSTRAINT IF EXISTS first_name_length;

-- 2. EMP_CONTACT_DETAIL - allow null email/mobile for draft saves
ALTER TABLE emp_contact_detail ALTER COLUMN mobile_no DROP NOT NULL;
ALTER TABLE emp_contact_detail ALTER COLUMN email_id DROP NOT NULL;

-- Drop format check constraints (fail on null or invalid draft data)
ALTER TABLE emp_contact_detail DROP CONSTRAINT IF EXISTS mobile_format;
ALTER TABLE emp_contact_detail DROP CONSTRAINT IF EXISTS email_format;

-- 3. EMP_JOB_DETAIL - allow null join date for draft saves
ALTER TABLE emp_job_detail ALTER COLUMN date_of_joining DROP NOT NULL;
ALTER TABLE emp_job_detail DROP CONSTRAINT IF EXISTS doj_not_future;

-- 4. EMP_KYC_DETAIL - all KYC fields optional for drafts
ALTER TABLE emp_kyc_detail ALTER COLUMN kyc_type_fk DROP NOT NULL;
ALTER TABLE emp_kyc_detail ALTER COLUMN name_in_kyc DROP NOT NULL;
ALTER TABLE emp_kyc_detail ALTER COLUMN kyc_no DROP NOT NULL;

-- 5. EMP_BANK_DETAIL - allow null bank fields for draft saves
ALTER TABLE emp_bank_detail ALTER COLUMN bank_registry_fk DROP NOT NULL;
ALTER TABLE emp_bank_detail ALTER COLUMN name_in_bank DROP NOT NULL;
ALTER TABLE emp_bank_detail ALTER COLUMN ac_no DROP NOT NULL;
ALTER TABLE emp_bank_detail DROP CONSTRAINT IF EXISTS ac_no_length;

-- 6. EMP_EDUCATION_DETAIL - qualification optional for drafts
ALTER TABLE emp_education_detail ALTER COLUMN qualification_fk DROP NOT NULL;

-- 7. EMP_FAMILY_DETAIL - all family fields optional for drafts
ALTER TABLE emp_family_detail ALTER COLUMN relation_name DROP NOT NULL;
ALTER TABLE emp_family_detail ALTER COLUMN relation_type_fk DROP NOT NULL;
