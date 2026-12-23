-- Profile picture and appearance per user (added 29 November 2026).
-- avatar       : the photo, already cropped to a square and resized to 256 x 256, stored as PNG bytes (NULL = initials)
-- theme_mode   : LIGHT (Clair) or DARK (Sombre)
-- theme_accent : BRUN, BLEU, VERT or BORDEAUX
-- Run once on the rdv_usto database:  /usr/local/mysql/bin/mysql -u root -p rdv_usto < database/profile_and_theme.sql

ALTER TABLE users
    ADD COLUMN avatar       MEDIUMBLOB  NULL,
    ADD COLUMN theme_mode   VARCHAR(10) NOT NULL DEFAULT 'LIGHT',
    ADD COLUMN theme_accent VARCHAR(12) NOT NULL DEFAULT 'BRUN';
