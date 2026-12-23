package dao;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import model.Role;
import model.User;

/**
 * Sign-in with Touch ID: the Macs a person trusts. When Touch ID is turned on, this Mac receives a long
 * random token (kept in its Keychain, behind the fingerprint); the database keeps only the token's SHA-256
 * hash. Signing in with the finger sends the token back. The password is never stored anywhere.
 * Changing or resetting the password, or turning Touch ID off, revokes the token.
 */
public class TrustedDeviceDao {

    private static final SecureRandom RANDOM = new SecureRandom();

    /** Trusts this device for the person: returns the new token, to keep in the Keychain (never in the database). */
    public String enroll(int userId, String deviceName) throws SQLException {
        byte[] raw = new byte[32];
        RANDOM.nextBytes(raw);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        try (Connection c = Db.get()) {
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE trusted_devices SET revoked_at = NOW() WHERE user_id = ? AND device_name = ? AND revoked_at IS NULL")) {
                ps.setInt(1, userId);
                ps.setString(2, deviceName);
                ps.executeUpdate();                                  // one live token per person and Mac
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO trusted_devices (user_id, device_name, token_hash) VALUES (?, ?, ?)")) {
                ps.setInt(1, userId);
                ps.setString(2, deviceName);
                ps.setString(3, hash(token));
                ps.executeUpdate();
            }
        }
        new AccountEventDao().record(userId, AccountEventDao.TOUCH_ID_ON, null, deviceName);
        return token;
    }

    /** The active account this token belongs to, if the token is still valid; remembers when it was used. */
    public Optional<User> userForToken(String token) throws SQLException {
        if (token == null || token.isBlank()) return Optional.empty();
        String sql = "SELECT d.id, u.id, u.full_name, u.email, u.role, u.service_id FROM trusted_devices d "
                   + "JOIN users u ON u.id = d.user_id WHERE d.token_hash = ? AND d.revoked_at IS NULL AND u.active = TRUE";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, hash(token.trim()));
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                try (PreparedStatement up = c.prepareStatement("UPDATE trusted_devices SET last_used_at = NOW() WHERE id = ?")) {
                    up.setInt(1, rs.getInt(1));
                    up.executeUpdate();
                }
                return Optional.of(new User(rs.getInt(2), rs.getString(3), rs.getString(4),
                        Role.valueOf(rs.getString(5)), (Integer) rs.getObject(6)));
            }
        }
    }

    /** Is Touch ID on for this person on this device? */
    public boolean isEnrolled(int userId, String deviceName) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT 1 FROM trusted_devices WHERE user_id = ? AND device_name = ? AND revoked_at IS NULL")) {
            ps.setInt(1, userId);
            ps.setString(2, deviceName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Turns Touch ID off for this person on this device. */
    public void revoke(int userId, String deviceName) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE trusted_devices SET revoked_at = NOW() WHERE user_id = ? AND device_name = ? AND revoked_at IS NULL")) {
            ps.setInt(1, userId);
            ps.setString(2, deviceName);
            if (ps.executeUpdate() > 0) new AccountEventDao().record(userId, AccountEventDao.TOUCH_ID_OFF, null, deviceName);
        }
    }

    /** Turns Touch ID off on every device of this person (the password changed or was reset). */
    public static void revokeAll(Connection c, int userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE trusted_devices SET revoked_at = NOW() WHERE user_id = ? AND revoked_at IS NULL")) {
            ps.setInt(1, userId);
            ps.executeUpdate();
        }
        PasskeyDao.removeAll(c, userId);           // and Face ID on their phones
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);             // every Java has SHA-256
        }
    }
}
