-- Support: a fifth role (help desk) and the help requests ("tickets") students send to it.
-- Run once on the rdv_usto database.

ALTER TABLE users MODIFY role ENUM('STUDENT','MANAGER','DEPT_MANAGER','ADMIN','SUPPORT')
    COLLATE utf8mb4_unicode_ci NOT NULL;

CREATE TABLE IF NOT EXISTS support_tickets (
    id             INT AUTO_INCREMENT PRIMARY KEY,
    student_id     INT NOT NULL,
    subject        VARCHAR(150) NOT NULL,
    category       ENUM('ACCOUNT','BOOKING','RECEIPT','OTHER') NOT NULL DEFAULT 'OTHER',
    status         ENUM('NEW','IN_PROGRESS','WAITING','RESOLVED') NOT NULL DEFAULT 'NEW',
    assigned_to    INT NULL,
    from_assistant BOOLEAN NOT NULL DEFAULT FALSE,
    transcript     TEXT NULL,
    created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    resolved_at    DATETIME NULL,
    KEY idx_tickets_status (status, updated_at),
    KEY idx_tickets_student (student_id, updated_at),
    CONSTRAINT fk_tickets_student FOREIGN KEY (student_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_tickets_assigned FOREIGN KEY (assigned_to) REFERENCES users (id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS support_messages (
    id         INT AUTO_INCREMENT PRIMARY KEY,
    ticket_id  INT NOT NULL,
    author_id  INT NOT NULL,
    body       TEXT NOT NULL,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_messages_ticket (ticket_id, created_at),
    CONSTRAINT fk_messages_ticket FOREIGN KEY (ticket_id) REFERENCES support_tickets (id) ON DELETE CASCADE,
    CONSTRAINT fk_messages_author FOREIGN KEY (author_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- demo support member (no password: set one before using it)
INSERT IGNORE INTO users (full_name, email, password_hash, role)
VALUES ('Meriem Talbi', 'support@usto.dz', '!a-definir', 'SUPPORT');
