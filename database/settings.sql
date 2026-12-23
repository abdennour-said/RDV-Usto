-- =====================================================================
-- Settings of the managers (their service) and of the administrator (the whole platform)
-- Run once, after the other scripts.
-- =====================================================================

-- ---------- Manager: booking rules and instructions of the service ----------
ALTER TABLE services
    ADD COLUMN booking_horizon_days   INT     NOT NULL DEFAULT 60,    -- students book at most N days ahead
    ADD COLUMN min_notice_hours       INT     NOT NULL DEFAULT 0,     -- at least N hours before the time
    ADD COLUMN max_active_per_student INT     NOT NULL DEFAULT 0,     -- coming appointments per student (0 = no limit)
    ADD COLUMN cancel_deadline_hours  INT     NOT NULL DEFAULT 0,     -- a student cancels at most N hours before
    ADD COLUMN auto_confirm           BOOLEAN NOT NULL DEFAULT FALSE, -- new appointments confirmed at once
    ADD COLUMN instructions           TEXT    NULL;                   -- "what to bring", shown to students

-- ---------- Manager: exceptional closures of the service ----------
CREATE TABLE IF NOT EXISTS service_closures (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    service_id  INT          NOT NULL,
    start_date  DATE         NOT NULL,
    end_date    DATE         NOT NULL,
    reason      VARCHAR(120) NOT NULL,
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_closures_service (service_id, end_date),
    CONSTRAINT fk_closures_service FOREIGN KEY (service_id) REFERENCES services (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- ---------- Manager: which events send them a notification; everyone: failed sign-ins ----------
ALTER TABLE users
    ADD COLUMN notify_bookings      BOOLEAN  NOT NULL DEFAULT TRUE,
    ADD COLUMN notify_cancellations BOOLEAN  NOT NULL DEFAULT TRUE,
    ADD COLUMN notify_requests      BOOLEAN  NOT NULL DEFAULT TRUE,
    ADD COLUMN failed_logins        INT      NOT NULL DEFAULT 0,
    ADD COLUMN locked_until         DATETIME NULL;

-- a notification can carry a longer text (the service's instructions when an appointment is confirmed)
ALTER TABLE notifications ADD COLUMN detail TEXT NULL;

-- ---------- Administrator: public holidays (every service is closed) ----------
CREATE TABLE IF NOT EXISTS public_holidays (
    day   DATE        PRIMARY KEY,
    name  VARCHAR(80) NOT NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- ---------- Administrator: platform settings (one row per setting) ----------
CREATE TABLE IF NOT EXISTS platform_settings (
    name   VARCHAR(40)  PRIMARY KEY,
    value  VARCHAR(500) NOT NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

INSERT IGNORE INTO platform_settings (name, value) VALUES
    ('maintenance', '0'),
    ('maintenance_message', 'La plateforme est en maintenance. Merci de revenir un peu plus tard.'),
    ('registration_open', '1'),
    ('allowed_domains', 'univ-usto.dz'),
    ('idle_logout_minutes', '0'),          -- 0 = never
    ('max_failed_logins', '5'),            -- 0 = never lock
    ('lockout_minutes', '15');
