-- =====================================================================
-- The step-by-step guide shown at a user's first login: remembered per account, so it is shown once,
-- on whichever computer the user signs in. Run once. Existing accounts will see the guide at their
-- next login (it can be skipped, and replayed later with "Guide" in the footer or F1).
-- =====================================================================
ALTER TABLE users ADD COLUMN guide_seen BOOLEAN NOT NULL DEFAULT FALSE;
