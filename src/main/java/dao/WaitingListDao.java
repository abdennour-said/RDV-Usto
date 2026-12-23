package dao;

import model.Notification;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Waiting list: on a day with no free time left, a student can wait for a place. When a place frees up
 * (cancelled or moved appointment), the first student in line is told at once; the place is not held for
 * them, so the notification says to book quickly. A student who books that day leaves the line.
 */
public class WaitingListDao {
    public static final String WAITING = "WAITING", NOTIFIED = "NOTIFIED", BOOKED = "BOOKED", LEFT = "LEFT";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");

    /** A place in line. {@code position}: 1 = next to be told (0 once told). */
    public record Entry(int id, int serviceId, String serviceName, LocalDate date, String status, int position) {}

    /**
     * The student joins the line for that day (again at the end if they had left it). Refused with the
     * reason when the day is past, still has free times, or they already have an appointment there that day.
     */
    public void join(int studentId, int serviceId, LocalDate date) throws SQLException {
        if (date.isBefore(LocalDate.now())) throw new BookingRuleException(model.Text.translate("Ce jour est déjà passé."));
        int duration = durationOf(serviceId);
        if (!new AvailabilityDao().findFreeTimes(serviceId, date, duration).isEmpty())
            throw new BookingRuleException(model.Text.translate("Il reste des places ce jour-là : réservez directement."));
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM appointments WHERE student_id = ? AND service_id = ? AND appt_date = ? AND status <> 'CANCELLED'")) {
            ps.setInt(1, studentId);
            ps.setInt(2, serviceId);
            ps.setDate(3, java.sql.Date.valueOf(date));
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                if (rs.getInt(1) > 0) throw new BookingRuleException(model.Text.translate(
                        "Vous avez déjà un rendez-vous dans ce service ce jour-là."));
            }
        }
        String sql = "INSERT INTO waiting_list (student_id, service_id, wish_date) VALUES (?, ?, ?) "
                   + "ON DUPLICATE KEY UPDATE status = 'WAITING', created_at = NOW(), notified_at = NULL";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, studentId);
            ps.setInt(2, serviceId);
            ps.setDate(3, java.sql.Date.valueOf(date));
            ps.executeUpdate();
        }
    }

    /** The student leaves the line for that day. */
    public int leave(int studentId, int serviceId, LocalDate date) throws SQLException {
        return setStatus(studentId, serviceId, date, LEFT, "status IN ('WAITING','NOTIFIED')");
    }

    /** Called after a booking: the student got a place that day, so they leave the line. */
    public void booked(int studentId, int serviceId, LocalDate date) {
        try {
            setStatus(studentId, serviceId, date, BOOKED, "status IN ('WAITING','NOTIFIED')");
        } catch (SQLException ex) {
            System.err.println("Waiting list not updated: " + ex.getMessage());
        }
    }

    /** This student's place for that day, or null when not in line. */
    public Entry entry(int studentId, int serviceId, LocalDate date) throws SQLException {
        for (Entry e : mine(studentId)) if (e.serviceId() == serviceId && e.date().equals(date)) return e;
        return null;
    }

    /** Every line this student is in, from today on. */
    public List<Entry> mine(int studentId) throws SQLException {
        String sql = "SELECT w.id, w.service_id, s.name, w.wish_date, w.status, "
                   + "(SELECT COUNT(*) FROM waiting_list o WHERE o.service_id = w.service_id AND o.wish_date = w.wish_date "
                   + "   AND o.status = 'WAITING' AND (o.created_at < w.created_at OR (o.created_at = w.created_at AND o.id < w.id))) "
                   + "FROM waiting_list w JOIN services s ON s.id = w.service_id "
                   + "WHERE w.student_id = ? AND w.wish_date >= ? AND w.status IN ('WAITING','NOTIFIED') ORDER BY w.wish_date";
        List<Entry> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, studentId);
            ps.setDate(2, java.sql.Date.valueOf(LocalDate.now()));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String status = rs.getString(5);
                    list.add(new Entry(rs.getInt(1), rs.getInt(2), rs.getString(3), rs.getDate(4).toLocalDate(), status,
                            WAITING.equals(status) ? rs.getInt(6) + 1 : 0));
                }
            }
        }
        return list;
    }

    /** How many students wait for a place in this service, from today on (shown to the managers). */
    public int waitingCount(int serviceId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM waiting_list WHERE service_id = ? AND wish_date >= ? AND status = 'WAITING'")) {
            ps.setInt(1, serviceId);
            ps.setDate(2, java.sql.Date.valueOf(LocalDate.now()));
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /**
     * A place freed up on that day (cancelled or moved appointment): the first student in line is told.
     * The row is claimed inside a transaction (FOR UPDATE), so two cancellations at once tell two different
     * students. Never throws: a waiting-list problem must not stop the cancellation. Returns the student told, or 0.
     */
    public int placeFreed(int serviceId, LocalDate date) {
        if (date == null || date.isBefore(LocalDate.now())) return 0;
        try (Connection c = Db.get()) {
            c.setAutoCommit(false);
            int id = 0, student = 0;
            try {
                try (PreparedStatement ps = c.prepareStatement("SELECT id, student_id FROM waiting_list "
                        + "WHERE service_id = ? AND wish_date = ? AND status = 'WAITING' ORDER BY created_at, id LIMIT 1 FOR UPDATE")) {
                    ps.setInt(1, serviceId);
                    ps.setDate(2, java.sql.Date.valueOf(date));
                    try (ResultSet rs = ps.executeQuery()) {
                        if (rs.next()) {
                            id = rs.getInt(1);
                            student = rs.getInt(2);
                        }
                    }
                }
                if (id > 0) try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE waiting_list SET status = 'NOTIFIED', notified_at = NOW() WHERE id = ?")) {
                    ps.setInt(1, id);
                    ps.executeUpdate();
                }
                c.commit();
            } catch (SQLException ex) {
                c.rollback();
                throw ex;
            } finally {
                c.setAutoCommit(true);
            }
            if (student > 0) notify(c, student, "Une place s'est libérée le " + date.format(DAY) + " au service "
                    + serviceName(c, serviceId) + ". Réservez-la vite dans « Prendre rendez-vous » : elle n'est pas gardée.");
            return student;
        } catch (SQLException ex) {
            System.err.println("Waiting list not checked: " + ex.getMessage());
            return 0;
        }
    }

    // ---------- helpers ----------
    private int setStatus(int studentId, int serviceId, LocalDate date, String status, String when) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("UPDATE waiting_list SET status = ? "
                + "WHERE student_id = ? AND service_id = ? AND wish_date = ? AND " + when)) {
            ps.setString(1, status);
            ps.setInt(2, studentId);
            ps.setInt(3, serviceId);
            ps.setDate(4, java.sql.Date.valueOf(date));
            return ps.executeUpdate();
        }
    }

    private static int durationOf(int serviceId) throws SQLException {
        model.Service s = new ServiceDao().findById(serviceId);
        return s == null ? 30 : s.durationMin();
    }

    private static String serviceName(Connection c, int serviceId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT name FROM services WHERE id = ?")) {
            ps.setInt(1, serviceId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : "?";
            }
        }
    }

    private static void notify(Connection c, int studentId, String message) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO notifications (user_id, kind, message, target, detail) VALUES (?, ?, ?, 'book', ?)")) {
            ps.setInt(1, studentId);
            ps.setString(2, Notification.APPOINTMENT);
            ps.setString(3, message.length() <= 255 ? message : message.substring(0, 254) + "…");
            ps.setString(4, "Cliquez ici pour réserver.");
            ps.executeUpdate();
        }
    }
}
