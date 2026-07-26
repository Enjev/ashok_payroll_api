-- Fix score column type in emp_education_detail table
-- The column was incorrectly created as INTEGER but should be VARCHAR(10)
-- to store grades like "First Class", "A+", "85%", etc.

ALTER TABLE emp_education_detail 
ALTER COLUMN score TYPE VARCHAR(10) USING score::VARCHAR;
