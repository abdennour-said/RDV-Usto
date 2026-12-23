-- Questions fréquentes (FAQ) per service (added 29 November 2026).
-- Managers write them for their own service; students read the published ones in "Aide".
-- position: display order inside a service (smaller first). published = FALSE keeps a draft hidden from students.
-- Run once on the rdv_usto database:  /usr/local/mysql/bin/mysql -u root -p rdv_usto < database/faq.sql

CREATE TABLE IF NOT EXISTS faqs (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    service_id  INT          NOT NULL,
    question    VARCHAR(200) NOT NULL,
    answer      TEXT         NOT NULL,
    position    INT          NOT NULL DEFAULT 0,
    published   BOOLEAN      NOT NULL DEFAULT TRUE,
    updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    updated_by  INT          NULL,
    INDEX idx_faqs_service (service_id, published, position),
    CONSTRAINT fk_faqs_service FOREIGN KEY (service_id) REFERENCES services (id) ON DELETE CASCADE,
    CONSTRAINT fk_faqs_user FOREIGN KEY (updated_by) REFERENCES users (id) ON DELETE SET NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;
