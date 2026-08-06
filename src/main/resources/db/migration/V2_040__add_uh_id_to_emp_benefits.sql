-- V2_036: Add UH ID Number column to emp_benefit_detail table
ALTER TABLE emp_benefit_detail ADD COLUMN IF NOT EXISTS uh_id_no VARCHAR(50);
