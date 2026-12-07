-- Flyway callback, run after every migrate (including when nothing was pending).
-- Attaches the change log triggers to any table that does not have them yet (see V2_174).
SELECT sys_attach_change_log();
