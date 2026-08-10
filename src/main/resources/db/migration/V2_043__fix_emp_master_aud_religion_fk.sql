-- V2_043: Rename religion to religion_fk in emp_master_aud to match EmpMaster entity and avoid Envers 500 errors

ALTER TABLE emp_master_aud RENAME COLUMN religion TO religion_fk;
