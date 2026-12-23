-- Support, part 2: consent to look at the account, internal notes, transfer to a service, account activity.
-- Run once on the rdv_usto database, after support.sql.

-- the student allows support to see their account (read only) while this request is open
ALTER TABLE support_tickets ADD COLUMN consent BOOLEAN NOT NULL DEFAULT FALSE;

-- a request passed on to a service: which service, and the request ("Aide") created there
ALTER TABLE support_tickets ADD COLUMN transferred_service_id INT NULL;
ALTER TABLE support_tickets ADD COLUMN transferred_request_id INT NULL;
ALTER TABLE support_tickets ADD CONSTRAINT fk_tickets_service FOREIGN KEY (transferred_service_id) REFERENCES services (id) ON DELETE SET NULL;
ALTER TABLE support_tickets ADD CONSTRAINT fk_tickets_request FOREIGN KEY (transferred_request_id) REFERENCES requests (id) ON DELETE SET NULL;

-- a note between support members: the student never sees it
ALTER TABLE support_messages ADD COLUMN internal BOOLEAN NOT NULL DEFAULT FALSE;

-- what happened on an account: sign-ins, wrong passwords, locks, password changes, support visits
CREATE TABLE IF NOT EXISTS account_events (
    id         INT AUTO_INCREMENT PRIMARY KEY,
    user_id    INT NOT NULL,
    kind       VARCHAR(20) NOT NULL,
    actor_id   INT NULL,
    detail     VARCHAR(255) NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_events_user (user_id, created_at),
    CONSTRAINT fk_events_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_events_actor FOREIGN KEY (actor_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
