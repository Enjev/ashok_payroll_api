-- Guarded: on environments whose schema was built by Hibernate ddl-auto before
-- Flyway actually ran, this table was already created with the target names
-- directly, so the unguarded renames fail with "column ... does not exist".

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'master_permission_settings' AND column_name = 'created_at') THEN
        ALTER TABLE master_permission_settings RENAME COLUMN created_at TO created_date_time;
    END IF;
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_name = 'master_permission_settings' AND column_name = 'updated_at') THEN
        ALTER TABLE master_permission_settings RENAME COLUMN updated_at TO updated_date_time;
    END IF;
END $$;
