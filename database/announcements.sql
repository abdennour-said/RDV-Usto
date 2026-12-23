-- Annonces (added 29 November 2026).
-- An administrator or a service manager writes an announcement; every targeted student receives it as a
-- notification (kind ANNOUNCEMENT) linked by notifications.announcement_id. Deleting an announcement
-- removes those notifications too (ON DELETE CASCADE).
--   service_id NULL  = sent by the administration
--   audience   ALL   = every active student
--   audience   SERVICE = students who have had an appointment or a request with audience_service_id
-- Run once on the rdv_usto database:  /usr/local/mysql/bin/mysql -u root -p rdv_usto < database/announcements.sql

CREATE TABLE IF NOT EXISTS announcements (
    id                  INT AUTO_INCREMENT PRIMARY KEY,
    author_id           INT           NULL,
    service_id          INT           NULL,                  -- the sender's service (NULL = administration)
    audience            VARCHAR(10)   NOT NULL,              -- ALL or SERVICE
    audience_service_id INT           NULL,                  -- for SERVICE: whose students
    title               VARCHAR(120)  NOT NULL,
    body                TEXT          NOT NULL,
    important           BOOLEAN       NOT NULL DEFAULT FALSE,
    recipients          INT           NOT NULL DEFAULT 0,    -- how many students received it
    created_at          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_announcements_service (service_id, created_at),
    CONSTRAINT fk_announcements_author FOREIGN KEY (author_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT fk_announcements_service FOREIGN KEY (service_id) REFERENCES services (id) ON DELETE CASCADE,
    CONSTRAINT fk_announcements_audience FOREIGN KEY (audience_service_id) REFERENCES services (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

ALTER TABLE notifications
    ADD COLUMN announcement_id INT NULL AFTER target,
    ADD CONSTRAINT fk_notifications_announcement FOREIGN KEY (announcement_id) REFERENCES announcements (id) ON DELETE CASCADE;
