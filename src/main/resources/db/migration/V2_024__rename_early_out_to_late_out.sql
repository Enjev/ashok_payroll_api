-- Guarded: on environments whose schema was built by Hibernate ddl-auto before
-- Flyway actually ran, the column was already created as late_out_mins directly
-- and early_out_mins never existed, so the unguarded rename fails with
-- "column early_out_mins does not exist".
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_name = 'master_shift' AND column_name = 'early_out_mins'
    ) THEN
        ALTER TABLE master_shift RENAME COLUMN early_out_mins TO late_out_mins;
    END IF;
END $$;
