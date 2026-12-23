-- Interface language per user (added 29 November 2026): fr, en or ar. NULL = never chosen (the language
-- used on the login screen is then kept and saved at the first sign-in).
-- Run once on the rdv_usto database:  /usr/local/mysql/bin/mysql -u root -p rdv_usto < database/language.sql

ALTER TABLE users ADD COLUMN language VARCHAR(2) NULL AFTER theme_accent;
