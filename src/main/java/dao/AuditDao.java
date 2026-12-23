package dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Audit log: who did what in the administrator space. */
public class AuditDao {

    public record AuditEntry(LocalDateTime when, String userName, String action) {}

    /** Most recent entries first. */
    public List<AuditEntry> latest(int limit) throws SQLException {
        String sql = "SELECT a.created_at, COALESCE(u.full_name, 'Système') AS user_name, a.action "
                   + "FROM audit_log a LEFT JOIN users u ON u.id = a.user_id "
                   + "ORDER BY a.created_at DESC, a.id DESC LIMIT ?";
        List<AuditEntry> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new AuditEntry(rs.getTimestamp("created_at").toLocalDateTime(),
                            rs.getString("user_name"), rs.getString("action")));
                }
            }
        }
        return list;
    }

    private static String like(String query) {
        String q = query == null ? "" : query.trim();
        return "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }

    /** Number of entries whose action or user name contains the text (empty text = all). */
    public int count(String query) throws SQLException {
        String sql = "SELECT COUNT(*) FROM audit_log a LEFT JOIN users u ON u.id = a.user_id "
                   + "WHERE a.action LIKE ? OR COALESCE(u.full_name, 'Système') LIKE ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, like(query));
            ps.setString(2, like(query));
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** One page of entries (most recent first) whose action or user name contains the text. */
    public List<AuditEntry> search(String query, int limit, int offset) throws SQLException {
        String sql = "SELECT a.created_at, COALESCE(u.full_name, 'Système') AS user_name, a.action "
                   + "FROM audit_log a LEFT JOIN users u ON u.id = a.user_id "
                   + "WHERE a.action LIKE ? OR COALESCE(u.full_name, 'Système') LIKE ? "
                   + "ORDER BY a.created_at DESC, a.id DESC LIMIT ? OFFSET ?";
        List<AuditEntry> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, like(query));
            ps.setString(2, like(query));
            ps.setInt(3, limit);
            ps.setInt(4, offset);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new AuditEntry(rs.getTimestamp("created_at").toLocalDateTime(),
                            rs.getString("user_name"), rs.getString("action")));
                }
            }
        }
        return list;
    }

    /** Records one operation (userId may be null for system actions). */
    public void log(Integer userId, String action) throws SQLException {
        String sql = "INSERT INTO audit_log (user_id, action) VALUES (?, ?)";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            if (userId == null) ps.setNull(1, Types.INTEGER);
            else ps.setInt(1, userId);
            ps.setString(2, action);
            ps.executeUpdate();
        }
    }
}