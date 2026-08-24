-- The personal-file report's Appointment Letter, Form F, and EPF Form 2 templates each
-- carry an "Authorised Signatory" name and designation for the branch issuing them.
-- Nullable: left blank for hand-signing when not configured, matching the report's
-- general fallback pattern for data that isn't modelled yet.
ALTER TABLE master_branch
    ADD COLUMN IF NOT EXISTS signatory_name        VARCHAR(255),
    ADD COLUMN IF NOT EXISTS signatory_designation  VARCHAR(100);
