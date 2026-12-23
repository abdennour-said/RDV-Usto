-- =====================================================================
-- Phone reminders 2 hours before an appointment (Web Push).
-- push_subscriptions: one row per phone where the user turned reminders on (the address given by the
-- phone's push service and its two encryption keys). reminder_2h_sent: the 2-hour reminder is sent once;
-- it is reset when the appointment is moved. Past appointments are marked as already reminded. Run once.
-- =====================================================================
CREATE TABLE IF NOT EXISTS push_subscriptions (
  id         INT AUTO_INCREMENT PRIMARY KEY,
  user_id    INT NOT NULL,
  endpoint   VARCHAR(600) NOT NULL,
  p256dh     VARCHAR(200) NOT NULL,
  auth       VARCHAR(60)  NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uq_push_endpoint (endpoint),
  CONSTRAINT fk_push_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

ALTER TABLE appointments ADD COLUMN reminder_2h_sent BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE appointments SET reminder_2h_sent = TRUE WHERE TIMESTAMP(appt_date, start_time) < NOW();
