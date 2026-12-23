-- New features (December 2026): rating after an appointment, waiting list for full days.
-- Run once on the rdv_usto database, after support_v2.sql.

-- the student's opinion of a finished appointment: 1 to 5 stars and an optional comment, once per appointment
CREATE TABLE IF NOT EXISTS appointment_ratings (
    appointment_id INT PRIMARY KEY,
    student_id     INT NOT NULL,
    service_id     INT NOT NULL,
    stars          TINYINT NOT NULL,
    comment        VARCHAR(500) NULL,
    created_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    KEY idx_ratings_service (service_id, created_at),
    CONSTRAINT chk_ratings_stars CHECK (stars BETWEEN 1 AND 5),
    CONSTRAINT fk_ratings_appt FOREIGN KEY (appointment_id) REFERENCES appointments (id) ON DELETE CASCADE,
    CONSTRAINT fk_ratings_student FOREIGN KEY (student_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_ratings_service FOREIGN KEY (service_id) REFERENCES services (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- a student waiting for a place on a full day; when a place frees up, the first in line is told
-- status: WAITING (in line), NOTIFIED (told a place is free), BOOKED (got an appointment that day), LEFT (left the list)
CREATE TABLE IF NOT EXISTS waiting_list (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    student_id  INT NOT NULL,
    service_id  INT NOT NULL,
    wish_date   DATE NOT NULL,
    status      VARCHAR(10) NOT NULL DEFAULT 'WAITING',
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    notified_at DATETIME NULL,
    UNIQUE KEY uq_waiting (student_id, service_id, wish_date),
    KEY idx_waiting_day (service_id, wish_date, status, created_at),
    CONSTRAINT fk_waiting_student FOREIGN KEY (student_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_waiting_service FOREIGN KEY (service_id) REFERENCES services (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
