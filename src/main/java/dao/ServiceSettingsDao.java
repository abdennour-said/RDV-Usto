package dao;

import model.Closure;
import model.NotifyPrefs;
import model.ServiceRules;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a manager sets for their service: booking rules, instructions for students, exceptional
 * closures, and their own notification preferences. Every change is limited to the manager's own
 * service ({@code serviceId} in each WHERE).
 */
public class ServiceSettingsDao {

    // ---------- booking rules and instructions ----------
    public ServiceRules rules(int serviceId) throws SQLException {
        String sql = "SELECT booking_horizon_days, min_notice_hours, max_active_per_student, cancel_deadline_hours, "
                   + "auto_confirm, instructions FROM services WHERE id = ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, serviceId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return new ServiceRules(serviceId, 60, 0, 0, 0, false, null);
                return new ServiceRules(serviceId, rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getInt(4),
                        rs.getBoolean(5), rs.getString(6));
            }
        }
    }

    public void saveRules(int serviceId, int horizonDays, int minNoticeHours, int maxActive,
                          int cancelDeadlineHours, boolean autoConfirm) throws SQLException {
        String sql = "UPDATE services SET booking_horizon_days = ?, min_notice_hours = ?, max_active_per_student = ?, "
                   + "cancel_deadline_hours = ?, auto_confirm = ? WHERE id = ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, horizonDays);
            ps.setInt(2, minNoticeHours);
            ps.setInt(3, maxActive);
            ps.setInt(4, cancelDeadlineHours);
            ps.setBoolean(5, autoConfirm);
            ps.setInt(6, serviceId);
            ps.executeUpdate();
        }
    }

    public void saveInstructions(int serviceId, String text) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("UPDATE services SET instructions = ? WHERE id = ?")) {
            if (text == null || text.isBlank()) ps.setNull(1, Types.VARCHAR);
            else ps.setString(1, text.strip());
            ps.setInt(2, serviceId);
            ps.executeUpdate();
        }
    }

    // ---------- exceptional closures ----------
    /** Closures that end today or later, soonest first. */
    public List<Closure> closures(int serviceId) throws SQLException {
        String sql = "SELECT id, service_id, start_date, end_date, reason FROM service_closures "
                   + "WHERE service_id = ? AND end_date >= CURDATE() ORDER BY start_date";
        List<Closure> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, serviceId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(new Closure(rs.getInt(1), rs.getInt(2), rs.getDate(3).toLocalDate(),
                        rs.getDate(4).toLocalDate(), rs.getString(5)));
            }
        }
        return list;
    }

    public void addClosure(int serviceId, LocalDate start, LocalDate end, String reason) throws SQLException {
        String sql = "INSERT INTO service_closures (service_id, start_date, end_date, reason) VALUES (?, ?, ?, ?)";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, serviceId);
            ps.setDate(2, java.sql.Date.valueOf(start));
            ps.setDate(3, java.sql.Date.valueOf(end));
            ps.setString(4, reason);
            ps.executeUpdate();
        }
    }

    public int deleteClosure(int id, int serviceId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "DELETE FROM service_closures WHERE id = ? AND service_id = ?")) {
            ps.setInt(1, id);
            ps.setInt(2, serviceId);
            return ps.executeUpdate();
        }
    }

    /**
     * Days between two dates when the service is closed, with the reason: its own closures and the
     * public holidays set by the administrator.
     */
    public Map<LocalDate, String> closedDays(int serviceId, LocalDate from, LocalDate to) throws SQLException {
        Map<LocalDate, String> days = new LinkedHashMap<>();
        try (Connection c = Db.get()) {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT day, name FROM public_holidays WHERE day BETWEEN ? AND ?")) {
                ps.setDate(1, java.sql.Date.valueOf(from));
                ps.setDate(2, java.sql.Date.valueOf(to));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) days.put(rs.getDate(1).toLocalDate(), rs.getString(2));
                }
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT start_date, end_date, reason FROM service_closures "
                  + "WHERE service_id = ? AND end_date >= ? AND start_date <= ?")) {
                ps.setInt(1, serviceId);
                ps.setDate(2, java.sql.Date.valueOf(from));
                ps.setDate(3, java.sql.Date.valueOf(to));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        LocalDate s = rs.getDate(1).toLocalDate(), e = rs.getDate(2).toLocalDate();
                        for (LocalDate d = s.isBefore(from) ? from : s; !d.isAfter(e) && !d.isAfter(to); d = d.plusDays(1)) {
                            days.putIfAbsent(d, rs.getString(3));
                        }
                    }
                }
            }
        }
        return days;
    }

    // ---------- the manager's notification preferences ----------
    public NotifyPrefs notifyPrefs(int userId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT notify_bookings, notify_cancellations, notify_requests FROM users WHERE id = ?")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? new NotifyPrefs(rs.getBoolean(1), rs.getBoolean(2), rs.getBoolean(3))
                                 : new NotifyPrefs(true, true, true);
            }
        }
    }

    public void saveNotifyPrefs(int userId, NotifyPrefs p) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE users SET notify_bookings = ?, notify_cancellations = ?, notify_requests = ? WHERE id = ?")) {
            ps.setBoolean(1, p.bookings());
            ps.setBoolean(2, p.cancellations());
            ps.setBoolean(3, p.requests());
            ps.setInt(4, userId);
            ps.executeUpdate();
        }
    }
}
