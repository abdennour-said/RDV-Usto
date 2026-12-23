package dao;

import model.Faq;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Questions fréquentes. Managers change only their own service's questions: every update and delete
 * carries {@code AND service_id = ?}, like the other manager actions.
 */
public class FaqDao {
    private static final String SELECT = "SELECT f.id, f.service_id, s.name AS service_name, f.question, f.answer, "
            + "f.position, f.published, f.updated_at FROM faqs f JOIN services s ON s.id = f.service_id ";

    /** Students: every published question of the active services, grouped by service then in order. */
    public List<Faq> published() throws SQLException {
        return query(SELECT + "WHERE f.published = TRUE AND s.active = TRUE ORDER BY s.id, f.position, f.id");
    }

    /** Manager: all the questions of one service, drafts included, in order. */
    public List<Faq> forService(int serviceId) throws SQLException {
        return query(SELECT + "WHERE f.service_id = ? ORDER BY f.position, f.id", serviceId);
    }

    /** Adds at the end of the service's list. */
    public void create(int serviceId, String question, String answer, boolean published, int userId) throws SQLException {
        String sql = "INSERT INTO faqs (service_id, question, answer, published, updated_by, position) "
                   + "SELECT ?, ?, ?, ?, ?, COALESCE(MAX(position), 0) + 1 FROM faqs WHERE service_id = ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, serviceId);
            ps.setString(2, question);
            ps.setString(3, answer);
            ps.setBoolean(4, published);
            ps.setInt(5, userId);
            ps.setInt(6, serviceId);
            ps.executeUpdate();
        }
    }

    /**
     * Adds the common questions ({@link model.CommonFaq}) the service does not have yet (same question text).
     * @return how many were added
     */
    public int addCommon(int serviceId, int userId) throws SQLException {
        java.util.Set<String> have = new java.util.HashSet<>();
        for (Faq f : forService(serviceId)) have.add(f.question().strip().toLowerCase());
        int added = 0;
        for (String[] qa : model.CommonFaq.ITEMS) {
            if (have.contains(qa[0].toLowerCase())) continue;
            create(serviceId, qa[0], qa[1], true, userId);
            added++;
        }
        return added;
    }

    public int update(int id, int serviceId, String question, String answer, boolean published, int userId) throws SQLException {
        String sql = "UPDATE faqs SET question = ?, answer = ?, published = ?, updated_by = ? WHERE id = ? AND service_id = ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, question);
            ps.setString(2, answer);
            ps.setBoolean(3, published);
            ps.setInt(4, userId);
            ps.setInt(5, id);
            ps.setInt(6, serviceId);
            return ps.executeUpdate();
        }
    }

    public int delete(int id, int serviceId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("DELETE FROM faqs WHERE id = ? AND service_id = ?")) {
            ps.setInt(1, id);
            ps.setInt(2, serviceId);
            return ps.executeUpdate();
        }
    }

    /** Swaps the positions of two questions of the same service (used by the ↑ / ↓ buttons). */
    public void swap(Faq a, Faq b, int serviceId) throws SQLException {
        String sql = "UPDATE faqs SET position = ? WHERE id = ? AND service_id = ?";
        try (Connection c = Db.get()) {
            c.setAutoCommit(false);
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setInt(1, b.position()); ps.setInt(2, a.id()); ps.setInt(3, serviceId); ps.executeUpdate();
                ps.setInt(1, a.position()); ps.setInt(2, b.id()); ps.setInt(3, serviceId); ps.executeUpdate();
                c.commit();
            } catch (SQLException e) {
                c.rollback();
                throw e;
            }
        }
    }

    private List<Faq> query(String sql, Object... params) throws SQLException {
        List<Faq> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new Faq(rs.getInt("id"), rs.getInt("service_id"), rs.getString("service_name"),
                            rs.getString("question"), rs.getString("answer"), rs.getInt("position"),
                            rs.getBoolean("published"), rs.getTimestamp("updated_at").toLocalDateTime()));
                }
            }
        }
        return list;
    }
}
