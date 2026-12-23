-- Icon chosen by the administrator for each service (added 29 November 2026).
-- NULL = automatic: the icon is guessed from the service name (Scolarité = cap, Orientation = compass, ...).
-- Values: CAP, COMPASS, PEOPLE, GLOBE, BUILDING, BOOK, HEALTH, BRIEFCASE, LAPTOP, SPORT, MONEY
-- Run once on the rdv_usto database:  /usr/local/mysql/bin/mysql -u root -p rdv_usto < database/service_icon.sql

ALTER TABLE services ADD COLUMN icon VARCHAR(20) NULL;
