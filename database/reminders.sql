-- =====================================================================
-- Reminders: the day before an appointment (in the 24 hours before it), the student gets a notification
-- "Rappel : …". This flag makes sure it is sent once; it is reset when the appointment is rescheduled.
-- Existing appointments in the past are marked as already reminded. Run once.
-- =====================================================================
ALTER TABLE appointments ADD COLUMN reminder_sent BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE appointments SET reminder_sent = TRUE WHERE TIMESTAMP(appt_date, start_time) < NOW();
