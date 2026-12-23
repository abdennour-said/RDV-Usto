-- Face ID on the phone (WebAuthn passkeys): only the public key is kept. The app creates this table by
-- itself the first time someone turns Face ID on (dao.PasskeyDao); this file is here for reference.
CREATE TABLE IF NOT EXISTS web_passkeys (
    credential_id VARCHAR(255) PRIMARY KEY,
    user_id       INT NOT NULL,
    public_key    VARBINARY(512) NOT NULL,
    sign_count    BIGINT NOT NULL DEFAULT 0,
    device        VARCHAR(120) NULL,
    created_at    TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    last_used_at  TIMESTAMP NULL,
    KEY ix_passkey_user (user_id),
    CONSTRAINT fk_passkey_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
