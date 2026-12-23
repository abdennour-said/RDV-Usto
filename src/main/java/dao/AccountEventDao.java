package dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;

/**
 * What happens to an account, kept for the support team's activity timeline: sign-ins, wrong passwords,
 * locks, password changes, unlocks, and each time support looks at the account. Writing an event never
 * stops the action it describes: a failure is only printed.
 */
public class AccountEventDao {
    public static final String LOGIN = "LOGIN";                       // signed in
    public static final String LOGIN_FAILED = "LOGIN_FAILED";         // wrong password
    public static final String LOCKED = "LOCKED";                     // too many wrong passwords
    public static final String LOGIN_BLOCKED = "LOGIN_BLOCKED";       // tried while locked
    public static final String PASSWORD_CHANGED = "PASSWORD_CHANGED"; // by the person
    public static final String PASSWORD_RESET = "PASSWORD_RESET";     // temporary password given by staff
    public static final String UNLOCKED = "UNLOCKED";                 // lock lifted by staff
    public static final String ACCOUNT_VIEWED = "ACCOUNT_VIEWED";     // support looked at the account (read only)
    public static final String LOGIN_TOUCH_ID = "LOGIN_TOUCH_ID";     // signed in with the fingerprint
    public static final String TOUCH_ID_ON = "TOUCH_ID_ON";           // Touch ID turned on (detail: the Mac)
    public static final String TOUCH_ID_OFF = "TOUCH_ID_OFF";         // Touch ID turned off (detail: the Mac)

    /** An event on {@code userId}; {@code actorId} is the staff member who did it (null: the person themself). */
    public void record(int userId, String kind, Integer actorId, String detail) {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO account_events (user_id, kind, actor_id, detail) VALUES (?, ?, ?, ?)")) {
            ps.setInt(1, userId);
            ps.setString(2, kind);
            if (actorId == null) ps.setNull(3, Types.INTEGER);
            else ps.setInt(3, actorId);
            ps.setString(4, detail == null ? null : detail.length() > 255 ? detail.substring(0, 255) : detail);
            ps.executeUpdate();
        } catch (SQLException ex) {
            System.err.println("Account event not written: " + ex.getMessage());
        }
    }

    /** The same, for the account with this e-mail (sign-in attempts only know the e-mail); unknown e-mail: nothing. */
    public void recordByEmail(String email, String kind) {
        if (email == null || email.isBlank()) return;
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO account_events (user_id, kind) SELECT id, ? FROM users WHERE email = ?")) {
            ps.setString(1, kind);
            ps.setString(2, email);
            ps.executeUpdate();
        } catch (SQLException ex) {
            System.err.println("Account event not written: " + ex.getMessage());
        }
    }
}
