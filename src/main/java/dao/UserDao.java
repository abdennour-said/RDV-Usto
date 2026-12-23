package dao;

import model.Registration;
import model.Role;
import model.StudentProfile;
import model.User;
import org.mindrot.jbcrypt.BCrypt;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public class UserDao {
    private final NotificationDao notifications = new NotificationDao();

    /**
     * Signs in with an e-mail, or, for students, with their matricule (an identifier without "@").
     * Managers and administrators always use their e-mail.
     */
    public Optional<User> authenticate(String identifier, String password) throws SQLException {
        boolean byEmail = identifier.contains("@");
        String sql = "SELECT id, full_name, email, password_hash, role, service_id FROM users WHERE "
                   + (byEmail ? "email = ?" : "student_number = ? AND role = 'STUDENT'") + " AND active = TRUE";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, identifier.trim());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next() && passwordMatches(password, rs.getString("password_hash"))) {
                    return Optional.of(new User(
                            rs.getInt("id"),
                            rs.getString("full_name"),
                            rs.getString("email"),
                            Role.valueOf(rs.getString("role")),
                            (Integer) rs.getObject("service_id")));
                }
            }
        }
        return Optional.empty();
    }

    /** A new student's department, chosen when registering (null = none). */
    public void setDepartmentByEmail(String email, Integer departmentId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("UPDATE users SET department_id = ? WHERE email = ?")) {
            if (departmentId == null) ps.setNull(1, java.sql.Types.INTEGER);
            else ps.setInt(1, departmentId);
            ps.setString(2, email);
            ps.executeUpdate();
        }
    }

    /** The e-mail behind what was typed at sign-in (a student's matricule gives their e-mail). */
    public String loginEmail(String identifier) throws SQLException {
        if (identifier.contains("@")) return identifier.trim();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT email FROM users WHERE student_number = ? AND role = 'STUDENT'")) {
            ps.setString(1, identifier.trim());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : identifier.trim();
            }
        }
    }

    /**
     * What a signed-in phone must still match: the account's role and a fingerprint of its password
     * (a hash of the stored hash, never the password). Null when the account is disabled or deleted.
     */
    public String accountStamp(int userId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT role, password_hash FROM users WHERE id = ? AND active = TRUE")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                String hash = rs.getString("password_hash");
                return rs.getString("role") + ":" + Integer.toHexString(hash == null ? 0 : hash.hashCode());
            }
        }
    }

    // ---------- password chosen by the administrator: the person must replace it ----------
    public boolean mustChangePassword(int userId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT must_change_password FROM users WHERE id = ?")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getBoolean(1);
            }
        }
    }

    /** The person's own new password (after a reset by the administrator); the obligation is lifted. */
    public void setOwnPassword(int userId, String newPassword) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE users SET password_hash = ?, must_change_password = FALSE WHERE id = ?")) {
            ps.setString(1, BCrypt.hashpw(newPassword, BCrypt.gensalt()));
            ps.setInt(2, userId);
            ps.executeUpdate();
            TrustedDeviceDao.revokeAll(c, userId);                   // a new password: Touch ID must be turned on again
        }
        new AccountEventDao().record(userId, AccountEventDao.PASSWORD_CHANGED, null, null);
    }

    // ---------- protection against guessed passwords (settings of the administrator) ----------
    /** Minutes the account with this e-mail stays locked (0 = not locked, or no such account). */
    public int lockedMinutes(String email) throws SQLException {
        String sql = "SELECT CEIL(TIMESTAMPDIFF(SECOND, NOW(), locked_until) / 60) FROM users "
                   + "WHERE email = ? AND locked_until > NOW()";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Math.max(1, rs.getInt(1)) : 0;
            }
        }
    }

    /**
     * Counts one more wrong password for this e-mail; at {@code max} wrong passwords in a row the account
     * is locked for {@code lockMinutes}. Returns true when the account has just been locked.
     */
    public boolean recordFailedLogin(String email, int max, int lockMinutes) throws SQLException {
        if (max <= 0) return false;
        try (Connection c = Db.get()) {
            try (PreparedStatement ps = c.prepareStatement("UPDATE users SET failed_logins = failed_logins + 1 WHERE email = ?")) {
                ps.setString(1, email);
                if (ps.executeUpdate() == 0) return false;                  // unknown e-mail: nothing to lock
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE users SET locked_until = NOW() + INTERVAL ? MINUTE, failed_logins = 0 "
                  + "WHERE email = ? AND failed_logins >= ?")) {
                ps.setInt(1, Math.max(1, lockMinutes));
                ps.setString(2, email);
                ps.setInt(3, max);
                return ps.executeUpdate() > 0;
            }
        }
    }

    /** A successful sign-in starts the count again. */
    public void clearFailedLogins(int userId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE users SET failed_logins = 0, locked_until = NULL WHERE id = ?")) {
            ps.setInt(1, userId);
            ps.executeUpdate();
        }
    }

    /** Personal and university details of a user (null if the id does not exist). */
    public StudentProfile profile(int userId) throws SQLException {
        String sql = "SELECT full_name, email, student_number, faculty, study_level, phone, personal_email "
                   + "FROM users WHERE id = ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new StudentProfile(
                        rs.getString("full_name"),
                        rs.getString("email"),
                        rs.getString("student_number"),
                        rs.getString("faculty"),
                        rs.getString("study_level"),
                        rs.getString("phone"),
                        rs.getString("personal_email"));
            }
        }
    }

    /** Profiles of several users at once (one query), keyed by user id. */
    public Map<Integer, StudentProfile> profiles(Collection<Integer> ids) throws SQLException {
        Map<Integer, StudentProfile> result = new HashMap<>();
        if (ids.isEmpty()) return result;
        String marks = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        String sql = "SELECT id, full_name, email, student_number, faculty, study_level, phone, personal_email "
                   + "FROM users WHERE id IN (" + marks + ")";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            int i = 1;
            for (Integer id : ids) ps.setInt(i++, id);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.put(rs.getInt("id"), new StudentProfile(
                            rs.getString("full_name"),
                            rs.getString("email"),
                            rs.getString("student_number"),
                            rs.getString("faculty"),
                            rs.getString("study_level"),
                            rs.getString("phone"),
                            rs.getString("personal_email")));
                }
            }
        }
        return result;
    }

    public boolean emailExists(String email) throws SQLException {
        return count("SELECT COUNT(*) FROM users WHERE email = ?", email) > 0;
    }

    public boolean studentNumberExists(String studentNumber) throws SQLException {
        return count("SELECT COUNT(*) FROM users WHERE student_number = ?", studentNumber) > 0;
    }

    /** Creates a STUDENT account. The password is stored as a BCrypt hash, never in clear text. */
    public void createStudent(Registration r) throws SQLException {
        String sql = "INSERT INTO users (full_name, email, password_hash, role, student_number, faculty, study_level, phone) "
                   + "VALUES (?,?,?,'STUDENT',?,?,?,?)";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, r.fullName());
            ps.setString(2, r.email());
            ps.setString(3, BCrypt.hashpw(r.password(), BCrypt.gensalt()));
            ps.setString(4, r.studentNumber());
            ps.setString(5, r.faculty());
            ps.setString(6, r.studyLevel());
            if (r.phone() == null || r.phone().isBlank()) ps.setNull(7, java.sql.Types.VARCHAR);
            else ps.setString(7, r.phone());
            ps.executeUpdate();
            notifications.studentRegistered(r.fullName(), r.email());            // tells the administrators
        }
    }
    /** Updates the details a student may edit himself. */
    public void updateContact(int userId, String phone, String personalEmail) throws SQLException {
        String sql = "UPDATE users SET phone = ?, personal_email = ? WHERE id = ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            if (phone == null || phone.isBlank()) ps.setNull(1, java.sql.Types.VARCHAR);
            else ps.setString(1, phone);
            if (personalEmail == null || personalEmail.isBlank()) ps.setNull(2, java.sql.Types.VARCHAR);
            else ps.setString(2, personalEmail);
            ps.setInt(3, userId);
            ps.executeUpdate();
        }
    }

    /** Changes the password after checking the current one. Returns false if the current password is wrong. */
    public boolean changePassword(int userId, String currentPassword, String newPassword) throws SQLException {
        try (Connection c = Db.get()) {
            String hash;
            try (PreparedStatement ps = c.prepareStatement("SELECT password_hash FROM users WHERE id = ?")) {
                ps.setInt(1, userId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return false;
                    hash = rs.getString(1);
                }
            }
            if (!passwordMatches(currentPassword, hash)) return false;
            try (PreparedStatement ps = c.prepareStatement("UPDATE users SET password_hash = ? WHERE id = ?")) {
                ps.setString(1, BCrypt.hashpw(newPassword, BCrypt.gensalt()));
                ps.setInt(2, userId);
                ps.executeUpdate();
            }
            TrustedDeviceDao.revokeAll(c, userId);                       // a new password: Touch ID must be turned on again
            new AccountEventDao().record(userId, AccountEventDao.PASSWORD_CHANGED, null, null);
            return true;
        }
    }
    // =====================================================================
    // Profile picture (PNG bytes, already cropped and resized by the interface) and appearance
    // =====================================================================
    /** The user's photo, or null when they have none. */
    public byte[] avatar(int userId) throws SQLException {
        return avatars(java.util.List.of(userId)).get(userId);
    }

    /** Photos of several users in one query; users without a photo are absent from the map. */
    public Map<Integer, byte[]> avatars(Collection<Integer> ids) throws SQLException {
        Map<Integer, byte[]> map = new HashMap<>();
        if (ids.isEmpty()) return map;
        String marks = String.join(",", java.util.Collections.nCopies(ids.size(), "?"));
        String sql = "SELECT id, avatar FROM users WHERE avatar IS NOT NULL AND id IN (" + marks + ")";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            int i = 1;
            for (Integer id : ids) ps.setInt(i++, id);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) map.put(rs.getInt(1), rs.getBytes(2));
            }
        }
        return map;
    }

    /** Saves the photo; {@code png} null removes it (initials are shown again). */
    public void saveAvatar(int userId, byte[] png) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("UPDATE users SET avatar = ? WHERE id = ?")) {
            if (png == null) ps.setNull(1, java.sql.Types.BLOB);
            else ps.setBytes(1, png);
            ps.setInt(2, userId);
            ps.executeUpdate();
        }
    }

    /** {mode, accent}, e.g. {"DARK", "BLEU"}; defaults {"LIGHT", "BLEU"}. */
    public String[] appearance(int userId) throws SQLException {
        try (Connection c = Db.get();
             PreparedStatement ps = c.prepareStatement("SELECT theme_mode, theme_accent FROM users WHERE id = ?")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new String[]{rs.getString(1), rs.getString(2)} : new String[]{"LIGHT", "BLEU"};
            }
        }
    }

    public void saveAppearance(int userId, String mode, String accent) throws SQLException {
        try (Connection c = Db.get();
             PreparedStatement ps = c.prepareStatement("UPDATE users SET theme_mode = ?, theme_accent = ? WHERE id = ?")) {
            ps.setString(1, mode);
            ps.setString(2, accent);
            ps.setInt(3, userId);
            ps.executeUpdate();
        }
    }

    /** "fr", "en", "ar", or null when the user never chose. */
    public String language(int userId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("SELECT language FROM users WHERE id = ?")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : null;
            }
        }
    }

    public void saveLanguage(int userId, String code) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("UPDATE users SET language = ? WHERE id = ?")) {
            ps.setString(1, code);
            ps.setInt(2, userId);
            ps.executeUpdate();
        }
    }

    private static int count(String sql, String value) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, value);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    // Sample users have a dummy hash: they must simply fail to log in, without an error.
    private static boolean passwordMatches(String password, String hash) {
        try {
            return BCrypt.checkpw(password, hash);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Whether the user already saw (or skipped) the first-login guide. True when the column is missing (guide.sql not run). */
    public boolean guideSeen(int userId) {
        try (java.sql.Connection c = Db.get(); java.sql.PreparedStatement ps = c.prepareStatement("SELECT guide_seen FROM users WHERE id = ?")) {
            ps.setInt(1, userId);
            try (java.sql.ResultSet rs = ps.executeQuery()) {
                return !rs.next() || rs.getBoolean(1);
            }
        } catch (java.sql.SQLException ex) {
            System.err.println("Guide state not read (run database/guide.sql): " + ex.getMessage());
            return true;                                 // no column: never force the guide on anyone
        }
    }

    /** The guide was finished or skipped: not shown again at login. */
    public void markGuideSeen(int userId) {
        try (java.sql.Connection c = Db.get(); java.sql.PreparedStatement ps = c.prepareStatement("UPDATE users SET guide_seen = TRUE WHERE id = ?")) {
            ps.setInt(1, userId);
            ps.executeUpdate();
        } catch (java.sql.SQLException ex) {
            System.err.println("Guide state not saved: " + ex.getMessage());
        }
    }
}
