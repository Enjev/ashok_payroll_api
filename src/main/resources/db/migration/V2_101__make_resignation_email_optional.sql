-- Make personal_email_address nullable in emp_exit_detail to allow optional email on resignation
ALTER TABLE emp_exit_detail ALTER COLUMN personal_email_address DROP NOT NULL;
