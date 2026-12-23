-- =====================================================================
-- Sign-in with Touch ID: each Mac where a person turned Touch ID on is a "trusted device". The Mac keeps a
-- random token in its Keychain, and the database keeps only the token's SHA-256 hash (never the token, never
-- the password). Changing or resetting the password, or turning Touch ID off, revokes the device.
-- Run once.
-- =====================================================================
CREATE TABLE IF NOT EXISTS trusted_devices (
    id            INT AUTO_INCREMENT PRIMARY KEY,
    user_id       INT NOT NULL,
    device_name   VARCHAR(120) NOT NULL,
    token_hash    CHAR(64) NOT NULL,
    created_at    TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_used_at  TIMESTAMP NULL,
    revoked_at    TIMESTAMP NULL,
    UNIQUE KEY uq_trusted_token (token_hash),
    KEY idx_trusted_user (user_id),
    CONSTRAINT fk_trusted_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
