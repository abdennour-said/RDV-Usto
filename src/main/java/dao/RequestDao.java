package dao;

import model.Request;
import model.RequestStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

public class RequestDao {
    private final NotificationDao notifications = new NotificationDao();

    private static final String BASE =
        "SELECT r.id, r.student_id, u.full_name AS student_name, "
      + "r.service_id, s.name AS service_name, r.subject, r.message, r.status, r.created_at, r.response "
      + "FROM requests r "
      + "JOIN users u ON u.id = r.student_id "
      + "JOIN services s ON s.id = r.service_id ";

    /** Requests received by a service, newest first (manager side). */
    public List<Request> findByService(int serviceId) throws SQLException {
        return query(BASE + "WHERE r.service_id = ? ORDER BY r.created_at DESC, r.id DESC", serviceId);
    }

    /** Requests sent by one student, newest first. */
    public List<Request> findByStudent(int studentId) throws SQLException {
        return query(BASE + "WHERE r.student_id = ? ORDER BY r.created_at DESC, r.id DESC", studentId);
    }

    /** Creates a request with status NEW. Returns the number of rows inserted (1). */
    public int create(int studentId, int serviceId, String subject, String message) throws SQLException {
        return createReturningId(studentId, serviceId, subject, message) > 0 ? 1 : 0;
    }

    /** The same, returning the new request's id (support's "Transférer au service" links to it). */
    public int createReturningId(int studentId, int serviceId, String subject, String message) throws SQLException {
        String sql = "INSERT INTO requests (student_id, service_id, subject, message, status) "
                   + "VALUES (?, ?, ?, ?, 'NEW')";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql, java.sql.Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, studentId);
            ps.setInt(2, serviceId);
            ps.setString(3, subject);
            ps.setString(4, message);
            if (ps.executeUpdate() == 0) return 0;
            notifications.requestSent(studentId, serviceId, subject);   // tells the managers
            try (java.sql.ResultSet rs = ps.getGeneratedKeys()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    /** Changes the status. The service id guards ownership. Returns rows changed. */
    public int updateStatus(int id, int serviceId, RequestStatus status) throws SQLException {
        String sql = "UPDATE requests SET status = ? WHERE id = ? AND service_id = ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, status.name());
            ps.setInt(2, id);
            ps.setInt(3, serviceId);
            int n = ps.executeUpdate();
            if (n > 0) notifications.requestAnswered(id, status, null);            // tells the student
            return n;
        }
    }

    /** Saves the manager's answer together with the new status. Returns rows changed. */
    public int respond(int id, int serviceId, RequestStatus status, String response) throws SQLException {
        String sql = "UPDATE requests SET status = ?, response = ? WHERE id = ? AND service_id = ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, status.name());
            ps.setString(2, response);
            ps.setInt(3, id);
            ps.setInt(4, serviceId);
            int n = ps.executeUpdate();
            if (n > 0) notifications.requestAnswered(id, status, response);        // tells the student
            return n;
        }
    }

    private List<Request> query(String sql, Object... params) throws SQLException {
        List<Request> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(map(rs));
            }
        }
        return list;
    }

    private static Request map(ResultSet rs) throws SQLException {
        return new Request(
                rs.getInt("id"),
                rs.getInt("student_id"),
                rs.getString("student_name"),
                rs.getInt("service_id"),
                rs.getString("service_name"),
                rs.getString("subject"),
                rs.getString("message"),
                RequestStatus.valueOf(rs.getString("status")),
                rs.getTimestamp("created_at").toLocalDateTime(),
                rs.getString("response"));
    }
}