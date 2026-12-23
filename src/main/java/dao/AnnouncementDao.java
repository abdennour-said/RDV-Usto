package dao;

import model.Announcement;
import model.Notification;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Annonces: written by an administrator ({@code senderServiceId} null) or a manager (their service id).
 * Sending one creates the announcement and one notification per targeted student in a single transaction.
 * A manager only sees and removes the announcements of their own service: every query carries
 * {@code AND service_id = ?}, like the other manager actions.
 */
public class AnnouncementDao {

    /** Active students reached by an audience; for SERVICE, those who had an appointment or a request there. */
    private static final String STUDENTS_ALL = "SELECT id FROM users WHERE role = 'STUDENT' AND active = 1";
    private static final String STUDENTS_OF_SERVICE = STUDENTS_ALL
            + " AND id IN (SELECT student_id FROM appointments WHERE service_id = ?"
            + " UNION SELECT student_id FROM requests WHERE service_id = ?)";

    /** A department's students, or the students who had an appointment or a request in one of its services. */
    private static final String STUDENTS_OF_DEPARTMENT = STUDENTS_ALL + " AND department_id = ?";
    private static final String STUDENTS_OF_DEPT_SERVICES = STUDENTS_ALL
            + " AND id IN (SELECT a.student_id FROM appointments a JOIN services s ON s.id = a.service_id WHERE s.department_id = ?"
            + " UNION SELECT r.student_id FROM requests r JOIN services s ON s.id = r.service_id WHERE s.department_id = ?)";

    private static String departmentStudents(String audience) {
        return Announcement.DEPT_SERVICES.equals(audience) ? STUDENTS_OF_DEPT_SERVICES : STUDENTS_OF_DEPARTMENT;
    }

    private static void bindDepartment(PreparedStatement ps, int from, String audience, int departmentId) throws SQLException {
        ps.setInt(from, departmentId);
        if (Announcement.DEPT_SERVICES.equals(audience)) ps.setInt(from + 1, departmentId);
    }

    /** Department manager: how many students an audience (DEPARTMENT or DEPT_SERVICES) reaches. */
    public int countDepartmentRecipients(String audience, int departmentId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM (" + departmentStudents(audience) + ") s")) {
            bindDepartment(ps, 1, audience, departmentId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** Department manager: saves the announcement and notifies the department's students. Returns how many. */
    public int sendDepartment(int authorId, int departmentId, String audience, String title, String body,
                              boolean important) throws SQLException {
        String aud = Announcement.DEPT_SERVICES.equals(audience) ? Announcement.DEPT_SERVICES : Announcement.DEPARTMENT;
        try (Connection c = Db.get()) {
            c.setAutoCommit(false);
            try {
                String senderName = "Département";
                try (PreparedStatement ps = c.prepareStatement("SELECT name FROM departments WHERE id = ?")) {
                    ps.setInt(1, departmentId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) senderName = rs.getString(1);
                    }
                }
                int id;
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO announcements (author_id, service_id, audience, audience_department_id, title, body, important) "
                      + "VALUES (?, NULL, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, authorId);
                    ps.setString(2, aud);
                    ps.setInt(3, departmentId);
                    ps.setString(4, title);
                    ps.setString(5, body);
                    ps.setBoolean(6, important);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        id = keys.getInt(1);
                    }
                }
                int sent;
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO notifications (user_id, kind, message, target, announcement_id) "
                      + "SELECT s.id, ?, ?, 'notifications', ? FROM (" + departmentStudents(aud) + ") s")) {
                    ps.setString(1, Notification.ANNOUNCEMENT);
                    ps.setString(2, fit("Annonce · " + senderName + " : " + title));
                    ps.setInt(3, id);
                    bindDepartment(ps, 4, aud, departmentId);
                    sent = ps.executeUpdate();
                }
                try (PreparedStatement ps = c.prepareStatement("UPDATE announcements SET recipients = ? WHERE id = ?")) {
                    ps.setInt(1, sent);
                    ps.setInt(2, id);
                    ps.executeUpdate();
                }
                c.commit();
                return sent;
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        }
    }

    /** Department manager: the department's announcements, newest first (the sender is the department). */
    public List<Announcement> historyDepartment(int departmentId) throws SQLException {
        String sql = "SELECT a.id, a.title, a.body, a.important, a.audience, NULL AS audience_service, "
                   + "d.name AS sender_service, u.full_name AS author, a.recipients, a.created_at, "
                   + "(SELECT COUNT(*) FROM notifications n WHERE n.announcement_id = a.id AND n.read_at IS NOT NULL) AS read_count "
                   + "FROM announcements a JOIN departments d ON d.id = a.audience_department_id "
                   + "LEFT JOIN users u ON u.id = a.author_id "
                   + "WHERE a.audience_department_id = ? ORDER BY a.created_at DESC, a.id DESC";
        List<Announcement> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, departmentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new Announcement(rs.getInt("id"), rs.getString("title"), rs.getString("body"),
                            rs.getBoolean("important"), rs.getString("audience"), rs.getString("audience_service"),
                            rs.getString("sender_service"), rs.getString("author"), rs.getInt("recipients"),
                            rs.getInt("read_count"), rs.getTimestamp("created_at").toLocalDateTime()));
                }
            }
        }
        return list;
    }

    /** Department manager: removes one of the department's announcements (and the students' notifications). */
    public int deleteDepartment(int id, int departmentId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "DELETE FROM announcements WHERE id = ? AND audience_department_id = ?")) {
            ps.setInt(1, id);
            ps.setInt(2, departmentId);
            return ps.executeUpdate();
        }
    }

    /** How many students would receive it (shown before sending). */
    public int countRecipients(String audience, Integer audienceServiceId) throws SQLException {
        boolean service = Announcement.SERVICE.equals(audience);
        String sql = "SELECT COUNT(*) FROM (" + (service ? STUDENTS_OF_SERVICE : STUDENTS_ALL) + ") s";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            if (service) {
                ps.setInt(1, audienceServiceId);
                ps.setInt(2, audienceServiceId);
            }
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /**
     * Saves the announcement and notifies its students. Returns how many students received it.
     * @param senderServiceId null for the administration, otherwise the manager's service
     */
    public int send(int authorId, Integer senderServiceId, String audience, Integer audienceServiceId,
                    String title, String body, boolean important) throws SQLException {
        boolean service = Announcement.SERVICE.equals(audience);
        try (Connection c = Db.get()) {
            c.setAutoCommit(false);
            try {
                String senderName = "Administration";
                if (senderServiceId != null) {
                    try (PreparedStatement ps = c.prepareStatement("SELECT name FROM services WHERE id = ?")) {
                        ps.setInt(1, senderServiceId);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) senderName = rs.getString(1);
                        }
                    }
                }
                int id;
                String insert = "INSERT INTO announcements (author_id, service_id, audience, audience_service_id, title, body, important) "
                              + "VALUES (?, ?, ?, ?, ?, ?, ?)";
                try (PreparedStatement ps = c.prepareStatement(insert, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, authorId);
                    ps.setObject(2, senderServiceId);
                    ps.setString(3, service ? Announcement.SERVICE : Announcement.ALL);
                    ps.setObject(4, service ? audienceServiceId : null);
                    ps.setString(5, title);
                    ps.setString(6, body);
                    ps.setBoolean(7, important);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        id = keys.getInt(1);
                    }
                }

                // one notification per student, in one statement
                String message = fit("Annonce · " + senderName + " : " + title);
                String notify = "INSERT INTO notifications (user_id, kind, message, target, announcement_id) "
                              + "SELECT s.id, ?, ?, 'notifications', ? FROM (" + (service ? STUDENTS_OF_SERVICE : STUDENTS_ALL) + ") s";
                int sent;
                try (PreparedStatement ps = c.prepareStatement(notify)) {
                    ps.setString(1, Notification.ANNOUNCEMENT);
                    ps.setString(2, message);
                    ps.setInt(3, id);
                    if (service) {
                        ps.setInt(4, audienceServiceId);
                        ps.setInt(5, audienceServiceId);
                    }
                    sent = ps.executeUpdate();
                }
                try (PreparedStatement ps = c.prepareStatement("UPDATE announcements SET recipients = ? WHERE id = ?")) {
                    ps.setInt(1, sent);
                    ps.setInt(2, id);
                    ps.executeUpdate();
                }
                c.commit();
                return sent;
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        }
    }

    /** Newest first. A manager gets their service's announcements; the administration ({@code null}) gets all. */
    public List<Announcement> history(Integer serviceId) throws SQLException {
        String sql = "SELECT a.id, a.title, a.body, a.important, a.audience, aud.name AS audience_service, "
                   + "snd.name AS sender_service, u.full_name AS author, a.recipients, a.created_at, "
                   + "(SELECT COUNT(*) FROM notifications n WHERE n.announcement_id = a.id AND n.read_at IS NOT NULL) AS read_count "
                   + "FROM announcements a "
                   + "LEFT JOIN services aud ON aud.id = a.audience_service_id "
                   + "LEFT JOIN services snd ON snd.id = a.service_id "
                   + "LEFT JOIN users u ON u.id = a.author_id "
                   + (serviceId != null ? "WHERE a.service_id = ? " : "")
                   + "ORDER BY a.created_at DESC, a.id DESC";
        List<Announcement> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            if (serviceId != null) ps.setInt(1, serviceId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new Announcement(rs.getInt("id"), rs.getString("title"), rs.getString("body"),
                            rs.getBoolean("important"), rs.getString("audience"), rs.getString("audience_service"),
                            rs.getString("sender_service"), rs.getString("author"), rs.getInt("recipients"),
                            rs.getInt("read_count"), rs.getTimestamp("created_at").toLocalDateTime()));
                }
            }
        }
        return list;
    }

    /** Removes it and, by cascade, the students' notifications. A manager can only remove their service's. */
    public int delete(int id, Integer serviceId) throws SQLException {
        String sql = "DELETE FROM announcements WHERE id = ?" + (serviceId != null ? " AND service_id = ?" : "");
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, id);
            if (serviceId != null) ps.setInt(2, serviceId);
            return ps.executeUpdate();
        }
    }

    /** The notification text column holds 255 characters. */
    private static String fit(String s) {
        return s.length() <= 255 ? s : s.substring(0, 254) + "…";
    }
}
