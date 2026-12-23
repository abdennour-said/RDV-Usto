package dao;

import model.Appointment;
import model.AppointmentStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

public class AppointmentDao {
    private final NotificationDao notifications = new NotificationDao();
    private final WaitingListDao waiting = new WaitingListDao();

    private static final String BASE =
        "SELECT a.id, a.reference, a.student_id, u.full_name AS student_name, "
      + "a.service_id, s.name AS service_name, a.appt_date, a.start_time, "
      + "a.duration_min, a.reason, a.status "
      + "FROM appointments a "
      + "JOIN users u ON u.id = a.student_id "
      + "JOIN services s ON s.id = a.service_id ";

    public List<Appointment> findByStudent(int studentId) throws SQLException {
        return query(BASE + "WHERE a.student_id = ? ORDER BY a.appt_date DESC, a.start_time DESC", studentId);
    }

    public List<Appointment> findByService(int serviceId) throws SQLException {
        return query(BASE + "WHERE a.service_id = ? ORDER BY a.appt_date, a.start_time", serviceId);
    }

    public List<Appointment> findAll() throws SQLException {
        return query(BASE + "ORDER BY a.appt_date, a.start_time");
    }

    /** True if a non-cancelled appointment already uses this service, date and start time. */
    public boolean isSlotTaken(int serviceId, LocalDate date, LocalTime time) throws SQLException {
        String sql = "SELECT COUNT(*) FROM appointments "
                   + "WHERE service_id = ? AND appt_date = ? AND start_time = ? AND status <> 'CANCELLED'";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, serviceId);
            ps.setDate(2, java.sql.Date.valueOf(date));
            ps.setTime(3, java.sql.Time.valueOf(time));
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    /**
     * Creates an appointment and returns its reference (RDV-0013...). The service's rules are checked
     * first ({@link BookingRules}: a {@link BookingRuleException} explains a refusal). The status is
     * PENDING, or CONFIRMED at once when the service confirms automatically (the student is told).
     */
    public String create(int studentId, int serviceId, LocalDate date, LocalTime time,
                         int durationMin, String reason, String notes) throws SQLException {
        BookingRules.checkBooking(studentId, serviceId, date, time);
        boolean autoConfirm = new ServiceSettingsDao().rules(serviceId).autoConfirm();
        String sql = "INSERT INTO appointments "
                   + "(student_id, service_id, appt_date, start_time, duration_min, reason, notes, status) "
                   + "VALUES (?,?,?,?,?,?,?, " + (autoConfirm ? "'CONFIRMED'" : "'PENDING'") + ")";
        int id;
        String reference;
        // One transaction: the open window is locked (SELECT … FOR UPDATE) while its places are counted and the
        // appointment is written, so two students clicking at the same moment cannot both get the last place.
        try (Connection c = Db.get()) {
            c.setAutoCommit(false);
            try {
                checkSlot(c, serviceId, date, time, durationMin, -1);
                try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, studentId);
                    ps.setInt(2, serviceId);
                    ps.setDate(3, java.sql.Date.valueOf(date));
                    ps.setTime(4, java.sql.Time.valueOf(time));
                    ps.setInt(5, durationMin);
                    ps.setString(6, reason);
                    if (notes == null || notes.isBlank()) ps.setNull(7, Types.VARCHAR);
                    else ps.setString(7, notes);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        id = keys.getInt(1);
                    }
                }
                reference = String.format("RDV-%04d", id);
                try (PreparedStatement up = c.prepareStatement("UPDATE appointments SET reference = ? WHERE id = ?")) {
                    up.setString(1, reference);
                    up.setInt(2, id);
                    up.executeUpdate();
                }
                c.commit();
            } catch (SQLException | RuntimeException ex) {
                c.rollback();
                throw ex;
            } finally {
                c.setAutoCommit(true);
            }
        }
        waiting.booked(studentId, serviceId, date);            // got a place that day: out of the waiting list
        notifications.appointmentBooked(id);                   // tells the managers of the service
        notifications.appointmentReceipt(id);                  // and the student: the receipt (PDF) is ready
        if (autoConfirm) notifications.appointmentStatusChanged(id, AppointmentStatus.CONFIRMED);
        return reference;
    }

    /**
     * Inside a transaction: locks the open window that holds [time, time + duration) and checks the time is
     * still free and the window not full. {@code ignoreId}: an appointment not to count (the one being moved).
     * @throws BookingRuleException with the reason the student or the manager will read
     */
    private static void checkSlot(Connection c, int serviceId, LocalDate date, LocalTime time, int durationMin, int ignoreId)
            throws SQLException {
        LocalTime end = time.plusMinutes(durationMin);
        LocalTime winStart, winEnd;
        int capacity;
        String w = "SELECT start_time, end_time, capacity FROM availabilities "
                 + "WHERE service_id = ? AND slot_date = ? AND blocked = FALSE AND start_time <= ? AND end_time >= ? "
                 + "ORDER BY start_time LIMIT 1 FOR UPDATE";
        try (PreparedStatement ps = c.prepareStatement(w)) {
            ps.setInt(1, serviceId);
            ps.setDate(2, java.sql.Date.valueOf(date));
            ps.setTime(3, java.sql.Time.valueOf(time));
            ps.setTime(4, java.sql.Time.valueOf(end));
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new BookingRuleException(model.Text.translate(
                        "Cet horaire n'est pas ouvert à la réservation. Choisissez une heure proposée."));
                winStart = rs.getTime(1).toLocalTime();
                winEnd = rs.getTime(2).toLocalTime();
                capacity = rs.getInt(3);
            }
        }
        String a = "SELECT start_time, duration_min FROM appointments "
                 + "WHERE service_id = ? AND appt_date = ? AND status <> 'CANCELLED' AND id <> ?";
        int inWindow = 0;
        try (PreparedStatement ps = c.prepareStatement(a)) {
            ps.setInt(1, serviceId);
            ps.setDate(2, java.sql.Date.valueOf(date));
            ps.setInt(3, ignoreId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    LocalTime s = rs.getTime(1).toLocalTime(), e = s.plusMinutes(rs.getInt(2));
                    if (s.isBefore(end) && e.isAfter(time)) throw new BookingRuleException(model.Text.translate(
                            "Cet horaire vient d'être réservé par quelqu'un d'autre. Choisissez une autre heure."));
                    if (!s.isBefore(winStart) && s.isBefore(winEnd)) inWindow++;
                }
            }
        }
        if (inWindow >= capacity) throw new BookingRuleException(model.Text.translate(
                "Ce créneau est complet. Choisissez une autre heure ou un autre jour."));
    }

    /** A student cancels his own appointment (only while PENDING or CONFIRMED). Returns 1 if cancelled, 0 if not allowed. */
    public int cancelByStudent(int appointmentId, int studentId) throws SQLException {
        Appointment a = findById(appointmentId);
        if (a != null && a.studentId() == studentId) BookingRules.checkCancel(a);   // too late? explains why
        String sql = "UPDATE appointments SET status = 'CANCELLED' "
                   + "WHERE id = ? AND student_id = ? AND status IN ('PENDING','CONFIRMED')";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, appointmentId);
            ps.setInt(2, studentId);
            int n = ps.executeUpdate();
            if (n > 0) {
                notifications.appointmentCancelledByStudent(appointmentId);
                waiting.placeFreed(a.serviceId(), a.date());   // the first student waiting for that day is told
            }
            return n;
        }
    }
    
    /** One appointment with its student and service names, or null if it does not exist. */
    public Appointment findById(int id) throws SQLException {
        List<Appointment> list = query(BASE + "WHERE a.id = ?", id);
        return list.isEmpty() ? null : list.get(0);
    }

    /** Moves a pending or confirmed appointment to another date and start time. Returns rows changed. */
    public int reschedule(int appointmentId, LocalDate date, LocalTime time) throws SQLException {
        Appointment a = findById(appointmentId);
        if (a == null) return 0;
        String sql = "UPDATE appointments SET appt_date = ?, start_time = ?, reminder_sent = FALSE "   // a new reminder for the new time
                   + "WHERE id = ? AND status IN ('PENDING','CONFIRMED')";
        int n;
        try (Connection c = Db.get()) {
            c.setAutoCommit(false);                            // same lock as a booking: the new time cannot be taken meanwhile
            try {
                checkSlot(c, a.serviceId(), date, time, a.durationMin(), appointmentId);
                try (PreparedStatement ps = c.prepareStatement(sql)) {
                    ps.setDate(1, java.sql.Date.valueOf(date));
                    ps.setTime(2, java.sql.Time.valueOf(time));
                    ps.setInt(3, appointmentId);
                    n = ps.executeUpdate();
                }
                c.commit();
            } catch (SQLException | RuntimeException ex) {
                c.rollback();
                throw ex;
            } finally {
                c.setAutoCommit(true);
            }
        }
        if (n > 0) {
            resetTwoHourReminder(appointmentId);               // the new time gets its own 2-hour phone reminder
            notifications.appointmentRescheduled(appointmentId);
            if (!date.equals(a.date())) waiting.placeFreed(a.serviceId(), a.date());   // the old day has a place again
        }
        return n;
    }

    /** Separate from the move itself: before database/push.sql is run the column does not exist yet. */
    private static void resetTwoHourReminder(int appointmentId) {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE appointments SET reminder_2h_sent = FALSE WHERE id = ?")) {
            ps.setInt(1, appointmentId);
            ps.executeUpdate();
        } catch (SQLException ex) {
            System.err.println("2-hour reminder not reset (run database/push.sql): " + ex.getMessage());
        }
    }

    public void updateStatus(int appointmentId, AppointmentStatus status) throws SQLException {
        String sql = "UPDATE appointments SET status = ? WHERE id = ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, status.name());
            ps.setInt(2, appointmentId);
            if (ps.executeUpdate() > 0) {
                notifications.appointmentStatusChanged(appointmentId, status);
                if (status == AppointmentStatus.CANCELLED) {
                    Appointment a = findById(appointmentId);
                    if (a != null) waiting.placeFreed(a.serviceId(), a.date());
                }
            }
        }
    }

    private List<Appointment> query(String sql, Object... params) throws SQLException {
        List<Appointment> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(map(rs));
            }
        }
        return list;
    }

    private static Appointment map(ResultSet rs) throws SQLException {
        return new Appointment(
                rs.getInt("id"),
                rs.getString("reference"),
                rs.getInt("student_id"),
                rs.getString("student_name"),
                rs.getInt("service_id"),
                rs.getString("service_name"),
                rs.getDate("appt_date").toLocalDate(),
                rs.getTime("start_time").toLocalTime(),
                rs.getInt("duration_min"),
                rs.getString("reason"),
                AppointmentStatus.valueOf(rs.getString("status")));
    }
}