-- =====================================================================
-- Passwords reset by the administrator: the person must choose their own at the next sign-in.
-- Run once, after settings.sql. (The matricule is already unique: uq_student_number, so students
-- can also sign in with it.)
-- =====================================================================
ALTER TABLE users ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT FALSE;
