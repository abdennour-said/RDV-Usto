-- Notification center (added 29 November 2026).
-- One row per notification and per recipient. read_at stays NULL until the user opens or clears it.
-- Run once on the rdv_usto database:  /usr/local/mysql/bin/mysql -u root -p rdv_usto < database/notifications.sql

CREATE TABLE IF NOT EXISTS notifications (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    user_id     INT          NOT NULL,                 -- the recipient
    kind        VARCHAR(20)  NOT NULL,                 -- APPOINTMENT, REQUEST or ACCOUNT (chooses the icon colour)
    message     VARCHAR(255) NOT NULL,                 -- the French text shown to the user
    target      VARCHAR(32)  NULL,                     -- menu key opened on click: mine, help, appointments, requests, users
    created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    read_at     DATETIME     NULL,
    INDEX idx_notifications_user (user_id, read_at, created_at),
    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
