package dao;

import model.Holiday;
import model.PlatformSettings;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The administrator's settings for the whole platform, and the public holidays. */
public class PlatformDao {

    public PlatformSettings settings() throws SQLException {
        Map<String, String> v = new HashMap<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("SELECT name, value FROM platform_settings");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) v.put(rs.getString(1), rs.getString(2));
        }
        return new PlatformSettings(
                "1".equals(v.getOrDefault("maintenance", "0")),
                v.getOrDefault("maintenance_message", ""),
                "1".equals(v.getOrDefault("registration_open", "1")),
                v.getOrDefault("allowed_domains", "univ-usto.dz"),
                number(v.get("idle_logout_minutes"), 0),
                number(v.get("max_failed_logins"), 5),
                number(v.get("lockout_minutes"), 15));
    }

    /** The settings, or safe defaults if the database cannot be read (the app keeps working). */
    public PlatformSettings settingsOrDefaults() {
        try {
            return settings();
        } catch (SQLException ex) {
            System.err.println("Platform settings: " + ex.getMessage());
            return new PlatformSettings(false, "", true, "univ-usto.dz", 0, 0, 15);
        }
    }

    public void save(PlatformSettings s) throws SQLException {
        Map<String, String> v = new HashMap<>();
        v.put("maintenance", s.maintenance() ? "1" : "0");
        v.put("maintenance_message", s.maintenanceMessage() == null ? "" : s.maintenanceMessage().strip());
        v.put("registration_open", s.registrationOpen() ? "1" : "0");
        v.put("allowed_domains", String.join(", ", s.domains()));
        v.put("idle_logout_minutes", String.valueOf(s.idleLogoutMinutes()));
        v.put("max_failed_logins", String.valueOf(s.maxFailedLogins()));
        v.put("lockout_minutes", String.valueOf(s.lockoutMinutes()));
        String sql = "INSERT INTO platform_settings (name, value) VALUES (?, ?) ON DUPLICATE KEY UPDATE value = VALUES(value)";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (Map.Entry<String, String> e : v.entrySet()) {
                ps.setString(1, e.getKey());
                ps.setString(2, e.getValue());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    // ---------- public holidays ----------
    /** Holidays from today on, soonest first. */
    public List<Holiday> holidays() throws SQLException {
        List<Holiday> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT day, name FROM public_holidays WHERE day >= CURDATE() ORDER BY day");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) list.add(new Holiday(rs.getDate(1).toLocalDate(), rs.getString(2)));
        }
        return list;
    }

    /** Adds a holiday (a day already in the list keeps its name). Returns false if it was there. */
    public boolean addHoliday(LocalDate day, String name) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "INSERT IGNORE INTO public_holidays (day, name) VALUES (?, ?)")) {
            ps.setDate(1, java.sql.Date.valueOf(day));
            ps.setString(2, name);
            return ps.executeUpdate() > 0;
        }
    }

    public int deleteHoliday(LocalDate day) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("DELETE FROM public_holidays WHERE day = ?")) {
            ps.setDate(1, java.sql.Date.valueOf(day));
            return ps.executeUpdate();
        }
    }

    private static int number(String s, int fallback) {
        try {
            return s == null ? fallback : Integer.parseInt(s.trim());
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }
}
