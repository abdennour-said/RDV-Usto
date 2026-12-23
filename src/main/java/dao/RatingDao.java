package dao;

import model.Rating;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Ratings: after an appointment is "Terminé", its student gives 1 to 5 stars and an optional comment, once.
 * The service's managers see the average, how the stars are spread and the latest comments.
 */
public class RatingDao {

    /** What a service's managers see: the number of ratings, the average, how many of each star (index 0 = 1 star). */
    public record Summary(int count, double average, int[] perStar, List<Rating> latest) {}

    /**
     * The student rates their own finished appointment. Refused (BookingRuleException with the reason) when
     * the appointment is not theirs, not finished, or already rated.
     */
    public void rate(int appointmentId, int studentId, int stars, String comment) throws SQLException {
        if (stars < 1 || stars > 5) throw new BookingRuleException(model.Text.translate("Choisissez de 1 à 5 étoiles."));
        String c = comment == null || comment.isBlank() ? null : comment.strip();
        if (c != null && c.length() > 500) c = c.substring(0, 500);
        // INSERT … SELECT: written only if the appointment is this student's and is DONE (one statement, no race)
        String sql = "INSERT INTO appointment_ratings (appointment_id, student_id, service_id, stars, comment) "
                   + "SELECT id, student_id, service_id, ?, ? FROM appointments WHERE id = ? AND student_id = ? AND status = 'DONE'";
        try (Connection con = Db.get(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, stars);
            if (c == null) ps.setNull(2, Types.VARCHAR); else ps.setString(2, c);
            ps.setInt(3, appointmentId);
            ps.setInt(4, studentId);
            if (ps.executeUpdate() == 0) throw new BookingRuleException(model.Text.translate(
                    "Seul un rendez-vous terminé peut être noté."));
        } catch (java.sql.SQLIntegrityConstraintViolationException dup) {
            throw new BookingRuleException(model.Text.translate("Vous avez déjà donné votre avis sur ce rendez-vous."));
        }
    }

    /** The rating of one appointment, or null if none was given. */
    public Rating forAppointment(int appointmentId) throws SQLException {
        List<Rating> l = query(BASE + "WHERE r.appointment_id = ?", appointmentId);
        return l.isEmpty() ? null : l.get(0);
    }

    /** This student's finished appointments that are not rated yet (ids), newest first: the last 30 days only. */
    public List<Integer> unrated(int studentId) throws SQLException {
        String sql = "SELECT a.id FROM appointments a LEFT JOIN appointment_ratings r ON r.appointment_id = a.id "
                   + "WHERE a.student_id = ? AND a.status = 'DONE' AND r.appointment_id IS NULL AND a.appt_date >= ? "
                   + "ORDER BY a.appt_date DESC, a.start_time DESC";
        List<Integer> ids = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, studentId);
            ps.setDate(2, java.sql.Date.valueOf(LocalDate.now().minusDays(30)));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) ids.add(rs.getInt(1));
            }
        }
        return ids;
    }

    /** The service's ratings: count, average, spread, and the 5 latest ratings with their comment. */
    public Summary summary(int serviceId) throws SQLException {
        int[] per = new int[5];
        int count = 0, sum = 0;
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT stars, COUNT(*) FROM appointment_ratings WHERE service_id = ? GROUP BY stars")) {
            ps.setInt(1, serviceId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int s = rs.getInt(1), n = rs.getInt(2);
                    if (s >= 1 && s <= 5) per[s - 1] = n;
                    count += n;
                    sum += s * n;
                }
            }
        }
        List<Rating> latest = query(BASE + "WHERE r.service_id = ? ORDER BY r.created_at DESC LIMIT 5", serviceId);
        return new Summary(count, count == 0 ? 0 : (double) sum / count, per, latest);
    }

    private static final String BASE = "SELECT r.appointment_id, a.reference, u.full_name, r.stars, r.comment, r.created_at "
            + "FROM appointment_ratings r JOIN appointments a ON a.id = r.appointment_id JOIN users u ON u.id = r.student_id ";

    private List<Rating> query(String sql, int param) throws SQLException {
        List<Rating> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, param);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(new Rating(rs.getInt(1), rs.getString(2), rs.getString(3), rs.getInt(4),
                        rs.getString(5), rs.getTimestamp(6).toLocalDateTime()));
            }
        }
        return list;
    }
}
