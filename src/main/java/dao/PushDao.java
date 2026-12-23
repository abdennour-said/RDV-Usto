package dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * The phones where a user turned on reminders (Web Push, table push_subscriptions, database/push.sql).
 * A phone is known by the address its push service gave it (endpoint) and two keys used to encrypt
 * what is sent to it, so that only that phone can read the message.
 */
public class PushDao {

    /** One phone that receives reminders. */
    public record Subscription(int userId, String endpoint, String p256dh, String auth) {}

    /** Saves this phone for this user (the same phone signed in to another account moves to it). */
    public void save(int userId, String endpoint, String p256dh, String auth) throws SQLException {
        String sql = "INSERT INTO push_subscriptions (user_id, endpoint, p256dh, auth) VALUES (?,?,?,?) "
                   + "ON DUPLICATE KEY UPDATE user_id = VALUES(user_id), p256dh = VALUES(p256dh), auth = VALUES(auth)";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.setString(2, endpoint);
            ps.setString(3, p256dh);
            ps.setString(4, auth);
            ps.executeUpdate();
        }
    }

    /** Stops reminders on this phone, only if it belongs to this user. */
    public void remove(int userId, String endpoint) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "DELETE FROM push_subscriptions WHERE user_id = ? AND endpoint = ?")) {
            ps.setInt(1, userId);
            ps.setString(2, endpoint);
            ps.executeUpdate();
        }
    }

    /** Forgets a phone the push service no longer knows (the user removed the app or blocked it). */
    public void forget(String endpoint) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "DELETE FROM push_subscriptions WHERE endpoint = ?")) {
            ps.setString(1, endpoint);
            ps.executeUpdate();
        }
    }

    /** Whether reminders are on for this phone and this user. */
    public boolean has(int userId, String endpoint) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT 1 FROM push_subscriptions WHERE user_id = ? AND endpoint = ?")) {
            ps.setInt(1, userId);
            ps.setString(2, endpoint);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** Every phone of this user. */
    public List<Subscription> forUser(int userId) throws SQLException {
        List<Subscription> out = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT user_id, endpoint, p256dh, auth FROM push_subscriptions WHERE user_id = ?")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new Subscription(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getString(4)));
            }
        }
        return out;
    }
}
