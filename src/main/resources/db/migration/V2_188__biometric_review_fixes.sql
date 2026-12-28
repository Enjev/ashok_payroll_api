-- Fixes to the biometric machine feed.

-- 1. A punch that fails for a system reason is tried again after a growing wait instead of every few
--    seconds, so a short outage no longer needs someone to retry punches by hand.
ALTER TABLE device_punch_inbox ADD COLUMN IF NOT EXISTS next_attempt_at TIMESTAMP WITH TIME ZONE;

-- 2. Failure messages are shown to users, so internal error text already stored is replaced. The
--    server log has the detail against the punch number.
UPDATE device_punch_inbox
   SET message = 'Could not be added to attendance because of a system problem. Reference: PUNCH-' || inbox_id
 WHERE message IS NOT NULL
   AND (processing_status = 'ERROR' OR (processing_status = 'PENDING' AND attempts > 0));

-- 3. Why a copied person's fingerprints were left out (the two machines use different systems).
ALTER TABLE device_person_copy ADD COLUMN IF NOT EXISTS fingerprints_note VARCHAR(300);
