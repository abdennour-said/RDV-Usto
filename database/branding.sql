-- =====================================================================
-- The university's identity, chosen by the administrator: short name (top bar, window titles), full name
-- in French, Arabic and English, and the logo (a PNG without background; NULL = the logo shipped with
-- the application). One row. Run once.
-- =====================================================================
CREATE TABLE IF NOT EXISTS branding (
    id           TINYINT      NOT NULL PRIMARY KEY DEFAULT 1,
    short_name   VARCHAR(40)  NOT NULL,
    full_name    VARCHAR(150) NOT NULL,
    full_name_ar VARCHAR(150) NULL,
    full_name_en VARCHAR(150) NULL,
    logo         MEDIUMBLOB   NULL,
    updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT branding_one_row CHECK (id = 1)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci;

INSERT IGNORE INTO branding (id, short_name, full_name, full_name_ar, full_name_en) VALUES
    (1, 'USTO-MB', 'Université des Sciences et de la Technologie d''Oran',
     'جامعة وهران للعلوم والتكنولوجيا', 'University of Science and Technology of Oran');
