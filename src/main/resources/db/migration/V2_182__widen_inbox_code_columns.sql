-- The parser keeps up to 20 characters of each code field, but these columns held 10, so one odd
-- line could fail a whole batch and the machine would resend it forever.
ALTER TABLE device_punch_inbox ALTER COLUMN status_code TYPE VARCHAR(20);
ALTER TABLE device_punch_inbox ALTER COLUMN verify_code TYPE VARCHAR(20);
