package dao;

import model.Availability;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class AvailabilityDao {

    /**
     * Dates (today or later) on which the manager opened at least one slot for this service, within the
     * service's booking horizon, without its closures and the public holidays.
     */
    public List<LocalDate> findOpenDates(int serviceId, LocalDate from) throws SQLException {
        model.ServiceRules rules = new ServiceSettingsDao().rules(serviceId);
        LocalDate last = LocalDate.now().plusDays(rules.horizonDays());
        java.util.Map<LocalDate, String> closed = BookingRules.closedDays(serviceId, from, last);
        List<LocalDate> open = new ArrayList<>();
        for (LocalDate d : findWindowDates(serviceId, from)) {
            if (!d.isAfter(last) && !closed.containsKey(d)) open.add(d);
        }
        return open;
    }

    private List<LocalDate> findWindowDates(int serviceId, LocalDate from) throws SQLException {
        String sql = "SELECT DISTINCT slot_date FROM availabilities "
                   + "WHERE service_id = ? AND slot_date >= ? AND blocked = FALSE ORDER BY slot_date";
        List<LocalDate> dates = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, serviceId);
            ps.setDate(2, java.sql.Date.valueOf(from));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) dates.add(rs.getDate(1).toLocalDate());
            }
        }
        return dates;
    }

    /**
     * Start times still free on that date: every durationMin inside the open windows, minus booked times.
     * A window that already holds as many appointments as its capacity offers no time at all.
     */
    public List<LocalTime> findFreeTimes(int serviceId, LocalDate date, int durationMin) throws SQLException {
        if (BookingRules.dayProblem(serviceId, date) != null) return new ArrayList<>();   // closed or too far
        java.time.LocalDateTime earliest = BookingRules.earliest(serviceId);           // minimum notice
        List<LocalTime[]> windows = new ArrayList<>();
        Set<LocalTime> taken = new HashSet<>();

        try (Connection c = Db.get()) {
            String w = "SELECT start_time, end_time, capacity FROM availabilities "
                     + "WHERE service_id = ? AND slot_date = ? AND blocked = FALSE";
            try (PreparedStatement ps = c.prepareStatement(w)) {
                ps.setInt(1, serviceId);
                ps.setDate(2, java.sql.Date.valueOf(date));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        windows.add(new LocalTime[]{rs.getTime(1).toLocalTime(), rs.getTime(2).toLocalTime(),
                                LocalTime.ofSecondOfDay(Math.max(0, rs.getInt(3)))});   // capacity, kept as a number of seconds
                    }
                }
            }
            String a = "SELECT start_time FROM appointments "
                     + "WHERE service_id = ? AND appt_date = ? AND status <> 'CANCELLED'";
            try (PreparedStatement ps = c.prepareStatement(a)) {
                ps.setInt(1, serviceId);
                ps.setDate(2, java.sql.Date.valueOf(date));
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) taken.add(rs.getTime(1).toLocalTime());
                }
            }
        }

        boolean today = date.equals(LocalDate.now());
        LocalTime now = LocalTime.now();
        List<LocalTime> free = new ArrayList<>();
        for (LocalTime[] win : windows) {
            int capacity = win[2].toSecondOfDay();
            long booked = taken.stream().filter(x -> !x.isBefore(win[0]) && x.isBefore(win[1])).count();
            if (booked >= capacity) continue;                              // full: nothing more to offer here
            LocalTime t = win[0];
            while (!t.plusMinutes(durationMin).isAfter(win[1])) {
                if (!taken.contains(t) && !(today && !t.isAfter(now))
                        && !java.time.LocalDateTime.of(date, t).isBefore(earliest)) free.add(t);
                LocalTime next = t.plusMinutes(durationMin);
                if (!next.isAfter(t)) break; // safety: stop if the time wraps past midnight
                t = next;
            }
        }
        Collections.sort(free);
        return free;
    }

    // ---------- Manager: availability management ----------

    /** All windows of a service between two dates (blocked ones included). */
    public List<Availability> findByService(int serviceId, LocalDate from, LocalDate to)
            throws SQLException {
        String sql = "SELECT id, service_id, slot_date, start_time, end_time, capacity, blocked "
                   + "FROM availabilities "
                   + "WHERE service_id = ? AND slot_date BETWEEN ? AND ? "
                   + "ORDER BY slot_date, start_time";
        List<Availability> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, serviceId);
            ps.setDate(2, java.sql.Date.valueOf(from));
            ps.setDate(3, java.sql.Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(toAvailability(rs));
                }
            }
        }
        return list;
    }

    /** True if a window of this service on this date overlaps [start, end). */
    public boolean overlaps(int serviceId, LocalDate date, LocalTime start, LocalTime end)
            throws SQLException {
        String sql = "SELECT COUNT(*) FROM availabilities "
                   + "WHERE service_id = ? AND slot_date = ? "
                   + "AND start_time < ? AND end_time > ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, serviceId);
            ps.setDate(2, java.sql.Date.valueOf(date));
            ps.setTime(3, java.sql.Time.valueOf(end));
            ps.setTime(4, java.sql.Time.valueOf(start));
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    /**
     * Adds a new open window. Returns the number of rows inserted (1).
     * @throws BookingRuleException when the window is shorter than one appointment of the service, or
     *         its capacity is more than the appointments that fit in it
     */
    public int add(int serviceId, LocalDate date, LocalTime start, LocalTime end, int capacity)
            throws SQLException {
        int duration = durationOf(serviceId);
        long minutes = java.time.Duration.between(start, end).toMinutes();
        if (duration > 0 && minutes < duration) {
            throw new BookingRuleException(model.Text.translate("Ce créneau est trop court : un rendez-vous de ce service dure {0} min.")
                    .replace("{0}", String.valueOf(duration)));
        }
        long fits = duration > 0 ? minutes / duration : capacity;
        if (capacity < 1 || capacity > fits) {
            throw new BookingRuleException(model.Text.translate("Capacité impossible : ce créneau peut recevoir au plus {0} rendez-vous de {1} min.")
                    .replace("{0}", String.valueOf(fits)).replace("{1}", String.valueOf(duration)));
        }
        String sql = "INSERT INTO availabilities "
                   + "(service_id, slot_date, start_time, end_time, capacity, blocked) "
                   + "VALUES (?, ?, ?, ?, ?, FALSE)";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, serviceId);
            ps.setDate(2, java.sql.Date.valueOf(date));
            ps.setTime(3, java.sql.Time.valueOf(start));
            ps.setTime(4, java.sql.Time.valueOf(end));
            ps.setInt(5, capacity);
            return ps.executeUpdate();
        }
    }

    /** Blocks or reopens a window. The service id guards ownership. Returns rows changed. */
    public int setBlocked(int id, int serviceId, boolean blocked) throws SQLException {
        String sql = "UPDATE availabilities SET blocked = ? WHERE id = ? AND service_id = ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setBoolean(1, blocked);
            ps.setInt(2, id);
            ps.setInt(3, serviceId);
            return ps.executeUpdate();
        }
    }

    /** Deletes a window. The service id guards ownership. Returns rows deleted. */
    public int delete(int id, int serviceId) throws SQLException {
        String sql = "DELETE FROM availabilities WHERE id = ? AND service_id = ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, id);
            ps.setInt(2, serviceId);
            return ps.executeUpdate();
        }
    }

    /** Number of non-cancelled appointments starting inside a window (for warnings). */
    public int countBookings(int serviceId, LocalDate date, LocalTime start, LocalTime end)
            throws SQLException {
        String sql = "SELECT COUNT(*) FROM appointments "
                   + "WHERE service_id = ? AND appt_date = ? "
                   + "AND start_time >= ? AND start_time < ? AND status <> 'CANCELLED'";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, serviceId);
            ps.setDate(2, java.sql.Date.valueOf(date));
            ps.setTime(3, java.sql.Time.valueOf(start));
            ps.setTime(4, java.sql.Time.valueOf(end));
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private Availability toAvailability(ResultSet rs) throws SQLException {
        return new Availability(
                rs.getInt("id"),
                rs.getInt("service_id"),
                rs.getDate("slot_date").toLocalDate(),
                rs.getTime("start_time").toLocalTime(),
                rs.getTime("end_time").toLocalTime(),
                rs.getInt("capacity"),
                rs.getBoolean("blocked"));
    }

    /** The length of one appointment of the service, in minutes (0 if unknown). */
    static int durationOf(int serviceId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("SELECT duration_min FROM services WHERE id = ?")) {
            ps.setInt(1, serviceId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }
}
