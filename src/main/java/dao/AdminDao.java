package dao;

import model.Role;
import model.Service;
import org.mindrot.jbcrypt.BCrypt;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Queries for the administrator space (global figures across all services). */
public class AdminDao {

    public record ServiceOverview(int id, String name, boolean active, String manager, int booked, int capacity) {}
    public record DayActivity(LocalDate day, int booked, int honored) {}
    public record AccountRow(int id, String fullName, Role role, boolean active, String detail) {}
    public record ServiceCard(Service service, int managers, String firstManager) {}
    public record ReportFigures(int total, int confirmed, int pending, int cancelled) {}
    public record MonthCount(YearMonth month, int count) {}
    public record ManagerRow(int id, String fullName, String email, boolean active,
                             Integer serviceId, String serviceName) {}
    public record UserRow(int id, String fullName, String email, Role role, boolean active,
                          Integer serviceId, String serviceName, Integer departmentId, String departmentName) {}

    /** Non-cancelled appointments of all services on one day. */
    public int appointmentsOn(LocalDate day) throws SQLException {
        return count("SELECT COUNT(*) FROM appointments WHERE appt_date = ? AND status <> 'CANCELLED'", day);
    }

    /** {active services, all services}. */
    public int[] serviceCounts() throws SQLException {
        String sql = "SELECT SUM(active), COUNT(*) FROM services";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return new int[]{rs.getInt(1), rs.getInt(2)};
        }
    }

    /** Active accounts with this role. */
    public int countUsers(Role role) throws SQLException {
        return count("SELECT COUNT(*) FROM users WHERE role = ? AND active = TRUE", role.name());
    }

    public int countInactiveUsers() throws SQLException {
        return count("SELECT COUNT(*) FROM users WHERE active = FALSE");
    }

    /** Share of honored appointments among DONE + ABSENT ones, or -1 if there is no data. */
    public double presenceRate(LocalDate from, LocalDate to) throws SQLException {
        String sql = "SELECT SUM(status = 'DONE'), SUM(status = 'ABSENT') FROM appointments "
                   + "WHERE appt_date BETWEEN ? AND ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                int done = rs.getInt(1), absent = rs.getInt(2);
                return done + absent == 0 ? -1 : (double) done / (done + absent);
            }
        }
    }

    /** One entry per day between from and to (zeros for days without appointments). */
    public List<DayActivity> activity(LocalDate from, LocalDate to) throws SQLException {
        String sql = "SELECT appt_date, SUM(status <> 'CANCELLED'), SUM(status = 'DONE') FROM appointments "
                   + "WHERE appt_date BETWEEN ? AND ? GROUP BY appt_date";
        Map<LocalDate, int[]> byDay = new HashMap<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    byDay.put(rs.getDate(1).toLocalDate(), new int[]{rs.getInt(2), rs.getInt(3)});
                }
            }
        }
        List<DayActivity> list = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            int[] v = byDay.getOrDefault(d, new int[]{0, 0});
            list.add(new DayActivity(d, v[0], v[1]));
        }
        return list;
    }

    /** Every service with its first active manager, today's bookings and today's capacity (slots). */
    public List<ServiceOverview> servicesOverview(LocalDate day) throws SQLException {
        String sql = "SELECT s.id, s.name, s.active, "
                   + "(SELECT u.full_name FROM users u WHERE u.service_id = s.id AND u.role = 'MANAGER' "
                   + "   AND u.active = TRUE ORDER BY u.id LIMIT 1) AS manager, "
                   + "(SELECT COUNT(*) FROM appointments a WHERE a.service_id = s.id AND a.appt_date = ? "
                   + "   AND a.status <> 'CANCELLED') AS booked, "
                   + "(SELECT COALESCE(SUM(FLOOR(TIME_TO_SEC(TIMEDIFF(av.end_time, av.start_time)) / 60 / s.duration_min)), 0) "
                   + "   FROM availabilities av WHERE av.service_id = s.id AND av.slot_date = ? "
                   + "   AND av.blocked = FALSE) AS capacity "
                   + "FROM services s ORDER BY s.id";
        List<ServiceOverview> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(day));
            ps.setDate(2, Date.valueOf(day));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new ServiceOverview(rs.getInt("id"), rs.getString("name"), rs.getBoolean("active"),
                            rs.getString("manager"), rs.getInt("booked"), rs.getInt("capacity")));
                }
            }
        }
        return list;
    }

    /** Most recently created non-admin accounts. */
    public List<AccountRow> recentAccounts(int limit) throws SQLException {
        String sql = "SELECT u.id, u.full_name, u.role, u.active, u.faculty, u.study_level, s.name AS service_name "
                   + "FROM users u LEFT JOIN services s ON s.id = u.service_id "
                   + "WHERE u.role <> 'ADMIN' ORDER BY u.id DESC LIMIT ?";
        List<AccountRow> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Role role = Role.valueOf(rs.getString("role"));
                    String detail;
                    if (role == Role.MANAGER) {
                        String s = rs.getString("service_name");
                        detail = s == null ? "Responsable" : "Responsable · " + s;
                    } else {
                        String level = rs.getString("study_level");
                        String faculty = rs.getString("faculty");
                        String rest = ((level == null ? "" : level) + " " + (faculty == null ? "" : faculty)).trim();
                        detail = rest.isEmpty() ? "Étudiant" : "Étudiant · " + rest;
                    }
                    list.add(new AccountRow(rs.getInt("id"), rs.getString("full_name"), role,
                            rs.getBoolean("active"), detail));
                }
            }
        }
        return list;
    }

    // ---------- User management ----------

    /** Every account, sorted by name. */
    public List<UserRow> users() throws SQLException {
        String sql = "SELECT u.id, u.full_name, u.email, u.role, u.active, u.service_id, s.name AS service_name, "
                   + "u.department_id, d.name AS department_name "
                   + "FROM users u LEFT JOIN services s ON s.id = u.service_id "
                   + "LEFT JOIN departments d ON d.id = u.department_id ORDER BY u.full_name";
        List<UserRow> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new UserRow(rs.getInt("id"), rs.getString("full_name"), rs.getString("email"),
                        Role.valueOf(rs.getString("role")), rs.getBoolean("active"),
                        (Integer) rs.getObject("service_id"), rs.getString("service_name"),
                        (Integer) rs.getObject("department_id"), rs.getString("department_name")));
            }
        }
        return list;
    }

    /** True if another account (not exceptId) already uses this e-mail. */
    public boolean emailTaken(String email, int exceptId) throws SQLException {
        return count("SELECT COUNT(*) FROM users WHERE email = ? AND id <> ?", email, exceptId) > 0;
    }

    /** Creates an account; the password is stored as a BCrypt hash. */
    public void createUser(String fullName, String email, Role role, Integer serviceId,
                           boolean active, String password) throws SQLException {
        String sql = "INSERT INTO users (full_name, email, password_hash, role, active, service_id) "
                   + "VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, fullName);
            ps.setString(2, email);
            ps.setString(3, BCrypt.hashpw(password, BCrypt.gensalt()));
            ps.setString(4, role.name());
            ps.setBoolean(5, active);
            if (serviceId == null) ps.setNull(6, Types.INTEGER);
            else ps.setInt(6, serviceId);
            ps.executeUpdate();
        }
    }

    /** The department of a student or of a department manager (null = none). */
    public void setUserDepartment(int userId, Integer departmentId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("UPDATE users SET department_id = ? WHERE id = ?")) {
            if (departmentId == null) ps.setNull(1, Types.INTEGER);
            else ps.setInt(1, departmentId);
            ps.setInt(2, userId);
            ps.executeUpdate();
        }
    }

    /** The id of the account with this e-mail (after creating it), or -1. */
    public int idOf(String email) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("SELECT id FROM users WHERE email = ?")) {
            ps.setString(1, email);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : -1;
            }
        }
    }

    /** Updates name, e-mail, role, managed service and active flag. Returns rows changed. */
    public int updateUser(int id, String fullName, String email, Role role,
                          Integer serviceId, boolean active) throws SQLException {
        String sql = "UPDATE users SET full_name = ?, email = ?, role = ?, service_id = ?, active = ? WHERE id = ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, fullName);
            ps.setString(2, email);
            ps.setString(3, role.name());
            if (serviceId == null) ps.setNull(4, Types.INTEGER);
            else ps.setInt(4, serviceId);
            ps.setBoolean(5, active);
            ps.setInt(6, id);
            return ps.executeUpdate();
        }
    }

    /**
     * How an account signs in, for the administrator. The password itself is never readable: only
     * its BCrypt hash is stored, so this says nothing about it.
     */
    public record Credentials(String email, String studentNumber, boolean mustChange, java.time.LocalDateTime lockedUntil) {
        public boolean locked() { return lockedUntil != null && lockedUntil.isAfter(java.time.LocalDateTime.now()); }
    }

    public Credentials credentials(int id) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "SELECT email, student_number, must_change_password, locked_until FROM users WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                java.sql.Timestamp t = rs.getTimestamp(4);
                return new Credentials(rs.getString(1), rs.getString(2), rs.getBoolean(3), t == null ? null : t.toLocalDateTime());
            }
        }
    }

    /**
     * Gives the account a new random password and returns it, so the administrator can pass it on
     * (it is shown once, then only its hash remains). The person must choose their own password at the
     * next sign-in; a lock after wrong passwords is lifted.
     */
    public String resetToTemporary(int id) throws SQLException {
        String temp = temporaryPassword();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE users SET password_hash = ?, must_change_password = TRUE, failed_logins = 0, locked_until = NULL WHERE id = ?")) {
            ps.setString(1, BCrypt.hashpw(temp, BCrypt.gensalt()));
            ps.setInt(2, id);
            if (ps.executeUpdate() == 0) return null;
            TrustedDeviceDao.revokeAll(c, id);                       // Touch ID must be turned on again
            return temp;
        }
    }

    /** Lifts a lock after too many wrong passwords. */
    public void unlock(int id) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE users SET failed_logins = 0, locked_until = NULL WHERE id = ?")) {
            ps.setInt(1, id);
            ps.executeUpdate();
        }
    }

    /** Like "Usto-K7mP-4829": easy to read aloud, with letters and digits (no 0/O or 1/l to confuse). */
    private static String temporaryPassword() {
        java.security.SecureRandom r = new java.security.SecureRandom();
        String letters = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghjkmnpqrstuvwxyz", digits = "23456789";
        StringBuilder b = new StringBuilder("Usto-");
        for (int i = 0; i < 4; i++) b.append(letters.charAt(r.nextInt(letters.length())));
        b.append('-');
        for (int i = 0; i < 4; i++) b.append(digits.charAt(r.nextInt(digits.length())));
        return b.toString();
    }

    /** Sets a password typed by the administrator; the person must replace it at the next sign-in. */
    public int resetPassword(int id, String password) throws SQLException {
        String sql = "UPDATE users SET password_hash = ?, must_change_password = TRUE, failed_logins = 0, locked_until = NULL WHERE id = ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, BCrypt.hashpw(password, BCrypt.gensalt()));
            ps.setInt(2, id);
            int n = ps.executeUpdate();
            TrustedDeviceDao.revokeAll(c, id);                       // Touch ID must be turned on again
            return n;
        }
    }

    /** All services, active or not. */
    public List<Service> allServices() throws SQLException {
        String sql = "SELECT id, name, description, duration_min, location, active, icon FROM services ORDER BY id";
        List<Service> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new Service(rs.getInt("id"), rs.getString("name"), rs.getString("description"),
                        rs.getInt("duration_min"), rs.getString("location"), rs.getBoolean("active"), rs.getString("icon")));
            }
        }
        return list;
    }

    // ---------- Service management ----------

    /** Every service with its number of active managers and the first one's name. */
    public List<ServiceCard> serviceCards() throws SQLException {
        String sql = "SELECT s.id, s.name, s.description, s.duration_min, s.location, s.active, s.icon, "
                   + "(SELECT COUNT(*) FROM users u WHERE u.service_id = s.id AND u.role = 'MANAGER' "
                   + "   AND u.active = TRUE) AS managers, "
                   + "(SELECT u.full_name FROM users u WHERE u.service_id = s.id AND u.role = 'MANAGER' "
                   + "   AND u.active = TRUE ORDER BY u.id LIMIT 1) AS manager "
                   + "FROM services s ORDER BY s.id";
        List<ServiceCard> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Service svc = new Service(rs.getInt("id"), rs.getString("name"), rs.getString("description"),
                        rs.getInt("duration_min"), rs.getString("location"), rs.getBoolean("active"), rs.getString("icon"));
                list.add(new ServiceCard(svc, rs.getInt("managers"), rs.getString("manager")));
            }
        }
        return list;
    }

    /** True if another service (not exceptId) already has this name. */
    public boolean serviceNameTaken(String name, int exceptId) throws SQLException {
        return count("SELECT COUNT(*) FROM services WHERE name = ? AND id <> ?", name, exceptId) > 0;
    }

    /** {@code icon} null = automatic icon. */
    public void createService(String name, String description, int durationMin,
                              String location, boolean active, String icon) throws SQLException {
        String sql = "INSERT INTO services (name, description, duration_min, location, active, icon) VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, name);
            ps.setString(2, description);
            ps.setInt(3, durationMin);
            ps.setString(4, location);
            ps.setBoolean(5, active);
            ps.setString(6, icon);
            ps.executeUpdate();
        }
    }

    /** {@code icon} null = automatic icon. */
    public int updateService(int id, String name, String description, int durationMin,
                             String location, boolean active, String icon) throws SQLException {
        String sql = "UPDATE services SET name = ?, description = ?, duration_min = ?, location = ?, active = ?, icon = ? "
                   + "WHERE id = ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, name);
            ps.setString(2, description);
            ps.setInt(3, durationMin);
            ps.setString(4, location);
            ps.setBoolean(5, active);
            ps.setString(6, icon);
            ps.setInt(7, id);
            return ps.executeUpdate();
        }
    }

    // ---------- Manager assignment ----------

    /** Every manager account (active or not) with the service he is attached to, sorted by name. */
    public List<ManagerRow> managers() throws SQLException {
        String sql = "SELECT u.id, u.full_name, u.email, u.active, u.service_id, s.name AS service_name "
                   + "FROM users u LEFT JOIN services s ON s.id = u.service_id "
                   + "WHERE u.role = 'MANAGER' ORDER BY u.full_name";
        List<ManagerRow> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new ManagerRow(rs.getInt("id"), rs.getString("full_name"), rs.getString("email"),
                        rs.getBoolean("active"), (Integer) rs.getObject("service_id"),
                        rs.getString("service_name")));
            }
        }
        return list;
    }

    /** Attaches an active manager to a service (moves him if he had another one). Returns rows changed. */
    public int assignManager(int managerId, int serviceId) throws SQLException {
        String sql = "UPDATE users SET service_id = ? WHERE id = ? AND role = 'MANAGER' AND active = TRUE";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, serviceId);
            ps.setInt(2, managerId);
            return ps.executeUpdate();
        }
    }

    // ---------- Reports ----------

    /**
     * Global figures. "pending" = waiting for the service, "cancelled" = cancelled,
     * "confirmed" = every other status (confirmed, in progress, done, absent).
     */
    public ReportFigures reportFigures() throws SQLException {
        String sql = "SELECT COUNT(*) AS total, "
                   + "SUM(CASE WHEN status NOT IN ('PENDING','CANCELLED') THEN 1 ELSE 0 END) AS confirmed, "
                   + "SUM(CASE WHEN status = 'PENDING' THEN 1 ELSE 0 END) AS pending, "
                   + "SUM(CASE WHEN status = 'CANCELLED' THEN 1 ELSE 0 END) AS cancelled "
                   + "FROM appointments";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return new ReportFigures(rs.getInt("total"), rs.getInt("confirmed"),
                    rs.getInt("pending"), rs.getInt("cancelled"));
        }
    }

    /** Number of appointments per month for the {@code months} months ending with the current one (zeros included). */
    public List<MonthCount> monthlyCounts(int months) throws SQLException {
        YearMonth last = YearMonth.now();
        YearMonth first = last.minusMonths(months - 1L);
        Map<YearMonth, Integer> found = new HashMap<>();
        String sql = "SELECT YEAR(appt_date) AS y, MONTH(appt_date) AS m, COUNT(*) AS n FROM appointments "
                   + "WHERE appt_date BETWEEN ? AND ? GROUP BY YEAR(appt_date), MONTH(appt_date)";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(first.atDay(1)));
            ps.setDate(2, Date.valueOf(last.atEndOfMonth()));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) found.put(YearMonth.of(rs.getInt("y"), rs.getInt("m")), rs.getInt("n"));
            }
        }
        List<MonthCount> list = new ArrayList<>();
        for (YearMonth ym = first; !ym.isAfter(last); ym = ym.plusMonths(1)) {
            list.add(new MonthCount(ym, found.getOrDefault(ym, 0)));
        }
        return list;
    }

    private int count(String sql, Object... params) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                Object p = params[i];
                if (p instanceof LocalDate d) ps.setDate(i + 1, Date.valueOf(d));
                else if (p instanceof Integer n) ps.setInt(i + 1, n);
                else ps.setString(i + 1, String.valueOf(p));
            }
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }
}