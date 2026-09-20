-- ====================================================================================
-- V2_106 — Record the level a worker promotion was rejected AT
--
-- The promotion workflow is four sequential sign-offs (L1 Supervisor, L2 HOD, L3 GM,
-- L4 MD). On rejection the service writes status/rejection_reason/rejected_by/rejected_at
-- but deliberately does NOT advance current_level, and it does NOT stamp the rejecting
-- level's *_action_at column either (an *_action_at means "this level signed off", and a
-- rejection is not a sign-off).
--
-- The dossier screen therefore had to GUESS which level rejected, by looking at which
-- *_action_at timestamps existed. That guess is always one level too low: when the MD
-- rejects at L4, md_action_at is null and gm_action_at is set, so the screen blamed L3.
-- This column stores the level explicitly so nothing has to infer it.
-- ====================================================================================

ALTER TABLE emp_worker_grade_promotion
    ADD COLUMN IF NOT EXISTS rejected_at_level INT;

COMMENT ON COLUMN emp_worker_grade_promotion.rejected_at_level IS
    'Workflow level (1=Supervisor, 2=HOD, 3=GM, 4=MD) that rejected this request. NULL for '
    'requests that were never rejected. Set from current_level at rejection time because '
    'rejecting does not advance current_level; the *_action_at timestamps cannot be used to '
    'derive it, since a rejecting level never stamps its own action_at.';

-- Backfill for rows rejected before this column existed.
--
-- current_level is the authoritative answer, not a best-effort guess: it is NOT NULL, it is
-- only ever advanced by an APPROVE, and the reject path has never touched it. So for any
-- already-rejected row, current_level is exactly the level that was sitting on the request
-- when it was rejected — the same value the application will now write going forward.
--
-- The timestamp-derived CASE is only a guard for rows whose current_level is somehow outside
-- 1..4 (data imported or hand-patched around the application). It reads "the last level that
-- signed off had already passed the request on", i.e. gm_action_at set => the request was
-- standing at L4 when it was rejected, manager_action_at set => L3, and so on.
UPDATE emp_worker_grade_promotion
   SET rejected_at_level = CASE
           WHEN current_level BETWEEN 1 AND 4     THEN current_level
           WHEN md_action_at        IS NOT NULL   THEN 4
           WHEN gm_action_at        IS NOT NULL   THEN 4
           WHEN manager_action_at   IS NOT NULL   THEN 3
           WHEN supervisor_action_at IS NOT NULL  THEN 2
           ELSE 1
       END
 WHERE status = 'REJECTED'
   AND rejected_at_level IS NULL;
