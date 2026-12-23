-- =====================================================================
-- Academic departments (Informatique, Génie civil...): each has its own services and students, and a
-- department manager who manages every service of the department. Run once, after credentials.sql.
-- Existing services stay university-wide (no department): nothing changes until the admin creates departments.
-- =====================================================================
CREATE TABLE IF NOT EXISTS departments (
    id           INT AUTO_INCREMENT PRIMARY KEY,
    name         VARCHAR(100) NOT NULL UNIQUE,
    description  VARCHAR(255) NULL,
    active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

-- a service belongs to one department, or to none (university-wide: every student can use it)
ALTER TABLE services
    ADD COLUMN department_id INT NULL,
    ADD CONSTRAINT fk_services_department FOREIGN KEY (department_id) REFERENCES departments (id) ON DELETE SET NULL;

-- the new role, and the department of a student or of a department manager
ALTER TABLE users
    MODIFY COLUMN role ENUM('STUDENT','MANAGER','DEPT_MANAGER','ADMIN') NOT NULL,
    ADD COLUMN department_id INT NULL,
    ADD CONSTRAINT fk_users_department FOREIGN KEY (department_id) REFERENCES departments (id) ON DELETE SET NULL;

-- announcements of a department manager: DEPARTMENT (all its students) or DEPT_SERVICES (students of its services)
ALTER TABLE announcements
    MODIFY COLUMN audience VARCHAR(16) NOT NULL,
    ADD COLUMN audience_department_id INT NULL,
    ADD CONSTRAINT fk_announcements_department FOREIGN KEY (audience_department_id) REFERENCES departments (id) ON DELETE CASCADE;
