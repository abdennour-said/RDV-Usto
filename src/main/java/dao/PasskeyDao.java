package dao;

import model.Role;
import model.User;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Optional;

/**
 * Face ID on the phone (a "passkey", the web standard WebAuthn): the phone keeps a private key behind
 * Face ID and the database keeps only its public key. Signing in, the phone signs a random challenge with
 * Face ID and the server checks the signature with the public key. No password or secret is stored.
 * Changing or resetting the password removes the person's passkeys (see {@link TrustedDeviceDao#revokeAll}).
 * The table is created the first time it is needed (database/passkeys.sql has the same statement).
 */
public class PasskeyDao {

    public record Passkey(String credentialId, int userId, byte[] publicKey, long signCount) {}

    private static volatile boolean ready;

    private static void ensureTable(Connection c) throws SQLException {
        if (ready) return;
        try (Statement s = c.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS web_passkeys ("
                    + " credential_id VARCHAR(255) PRIMARY KEY,"
                    + " user_id INT NOT NULL,"
                    + " public_key VARBINARY(512) NOT NULL,"
                    + " sign_count BIGINT NOT NULL DEFAULT 0,"
                    + " device VARCHAR(120) NULL,"
                    + " created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,"
                    + " last_used_at TIMESTAMP NULL,"
                    + " KEY ix_passkey_user (user_id),"
                    + " CONSTRAINT fk_passkey_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE)");
        }
        ready = true;
    }

    public void add(String credentialId, int userId, byte[] publicKey, long signCount, String device) throws SQLException {
        try (Connection c = Db.get()) {
            ensureTable(c);
            try (PreparedStatement ps = c.prepareStatement(
                    "REPLACE INTO web_passkeys (credential_id, user_id, public_key, sign_count, device) VALUES (?, ?, ?, ?, ?)")) {
                ps.setString(1, credentialId);
                ps.setInt(2, userId);
                ps.setBytes(3, publicKey);
                ps.setLong(4, signCount);
                ps.setString(5, device == null ? null : device.substring(0, Math.min(120, device.length())));
                ps.executeUpdate();
            }
        }
        new AccountEventDao().record(userId, AccountEventDao.TOUCH_ID_ON, null, "Face ID (téléphone)");
    }

    public Optional<Passkey> find(String credentialId) throws SQLException {
        try (Connection c = Db.get()) {
            ensureTable(c);
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT credential_id, user_id, public_key, sign_count FROM web_passkeys WHERE credential_id = ?")) {
                ps.setString(1, credentialId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return Optional.empty();
                    return Optional.of(new Passkey(rs.getString(1), rs.getInt(2), rs.getBytes(3), rs.getLong(4)));
                }
            }
        }
    }

    public void used(String credentialId, long signCount) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE web_passkeys SET sign_count = ?, last_used_at = NOW() WHERE credential_id = ?")) {
            ps.setLong(1, signCount);
            ps.setString(2, credentialId);
            ps.executeUpdate();
        }
    }

    /** Removes one passkey of this person (Face ID turned off on that phone). */
    public void remove(String credentialId, int userId) throws SQLException {
        try (Connection c = Db.get()) {
            ensureTable(c);
            try (PreparedStatement ps = c.prepareStatement("DELETE FROM web_passkeys WHERE credential_id = ? AND user_id = ?")) {
                ps.setString(1, credentialId);
                ps.setInt(2, userId);
                if (ps.executeUpdate() > 0) new AccountEventDao().record(userId, AccountEventDao.TOUCH_ID_OFF, null, "Face ID (téléphone)");
            }
        }
    }

    public boolean has(String credentialId, int userId) throws SQLException {
        Optional<Passkey> p = find(credentialId);
        return p.isPresent() && p.get().userId() == userId;
    }

    /** The active account of a passkey's owner (empty if the account was deactivated). */
    public Optional<User> activeUser(int userId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT id, full_name, email, role, service_id FROM users WHERE id = ? AND active = TRUE")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                return Optional.of(new User(rs.getInt(1), rs.getString(2), rs.getString(3),
                        Role.valueOf(rs.getString(4)), (Integer) rs.getObject(5)));
            }
        }
    }

    /** Every passkey of this person goes (called with the password change, in the same connection). */
    static void removeAll(Connection c, int userId) {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM web_passkeys WHERE user_id = ?")) {
            ps.setInt(1, userId);
            ps.executeUpdate();
        } catch (SQLException noTableYet) {
            // nobody has turned Face ID on yet: nothing to remove
        }
    }
}
