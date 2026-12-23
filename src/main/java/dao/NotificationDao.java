package dao;

import model.AppointmentStatus;
import model.Notification;
import model.RequestStatus;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Notification center: reading a user's notifications, and writing them when something happens.
 *
 * The "event" methods (appointmentBooked, requestAnswered, ...) are called by the other DAOs right after
 * their own change succeeded. They never throw: a notification that cannot be written is printed and
 * skipped, so a booking or an answer is never lost because of a notification.
 */
public class NotificationDao {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    // =====================================================================
    // Reading (used by the bell and the Notifications page)
    // =====================================================================
    public int unreadCount(int userId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM notifications WHERE user_id = ? AND read_at IS NULL";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** Newest first; {@code unreadOnly} keeps only the ones not read yet; {@code limit} 0 = all. */
    public List<Notification> list(int userId, boolean unreadOnly, int limit) throws SQLException {
        // announcements bring their full text and their "important" flag along
        String sql = "SELECT n.id, n.user_id, n.kind, n.message, n.target, n.created_at, n.read_at, "
                   + "COALESCE(a.body, n.detail) AS body, COALESCE(a.important, FALSE) AS important "
                   + "FROM notifications n LEFT JOIN announcements a ON a.id = n.announcement_id "
                   + "WHERE n.user_id = ?" + (unreadOnly ? " AND n.read_at IS NULL" : "")
                   + " ORDER BY n.created_at DESC, n.id DESC" + (limit > 0 ? " LIMIT ?" : "");
        List<Notification> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, userId);
            if (limit > 0) ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new Notification(rs.getInt("id"), rs.getInt("user_id"), rs.getString("kind"),
                            rs.getString("message"), rs.getString("target"),
                            rs.getTimestamp("created_at").toLocalDateTime(), rs.getTimestamp("read_at") != null,
                            rs.getString("body"), rs.getBoolean("important")));
                }
            }
        }
        return list;
    }

    /** The user id guards ownership: nobody can mark someone else's notification. */
    public int markRead(int id, int userId) throws SQLException {
        String sql = "UPDATE notifications SET read_at = NOW() WHERE id = ? AND user_id = ? AND read_at IS NULL";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, id);
            ps.setInt(2, userId);
            return ps.executeUpdate();
        }
    }

    public int markAllRead(int userId) throws SQLException {
        String sql = "UPDATE notifications SET read_at = NOW() WHERE user_id = ? AND read_at IS NULL";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, userId);
            return ps.executeUpdate();
        }
    }

    // =====================================================================
    // Events: student actions -> the managers of the service
    // =====================================================================
    /** A student booked: every active manager of that service is told. */
    /**
     * To the student who just booked: the appointment is recorded and its receipt (PDF) is ready. A click on
     * the notification makes the PDF (target "receipt:<id>", see NotificationCenter).
     */
    public void appointmentReceipt(int appointmentId) {
        safely(() -> {
            Appt a = appt(appointmentId);
            if (a == null) return;
            insert(a.studentId, Notification.APPOINTMENT, "Votre rendez-vous " + a.reference + " (" + a.service + ", "
                    + a.date.format(DAY) + " à " + a.time.format(TIME) + ") est enregistré : votre justificatif PDF est prêt.",
                    "receipt:" + appointmentId, "Cliquez ici pour ouvrir le justificatif (PDF).");
        });
    }

    public void appointmentBooked(int appointmentId) {
        safely(() -> {
            Appt a = appt(appointmentId);
            if (a == null) return;
            toManagers(a.serviceId, Notification.APPOINTMENT, "Nouveau rendez-vous : " + a.student + ", le "
                    + a.date.format(DAY) + " à " + a.time.format(TIME) + " (" + a.reference + ").", "appointments",
                    "notify_bookings");
        });
    }

    public void appointmentCancelledByStudent(int appointmentId) {
        safely(() -> {
            Appt a = appt(appointmentId);
            if (a == null) return;
            toManagers(a.serviceId, Notification.APPOINTMENT, a.student + " a annulé son rendez-vous du "
                    + a.date.format(DAY) + " à " + a.time.format(TIME) + " (" + a.reference + ").", "appointments",
                    "notify_cancellations");
        });
    }

    public void requestSent(int studentId, int serviceId, String subject) {
        safely(() -> toManagers(serviceId, Notification.REQUEST,
                "Nouvelle demande de " + userName(studentId) + " : « " + subject + " ».", "requests", "notify_requests"));
    }

    // =====================================================================
    // Events: manager actions -> the student
    // =====================================================================
    /** CONFIRMED, CANCELLED, DONE and ABSENT tell the student; PENDING and IN_PROGRESS do not. */
    public void appointmentStatusChanged(int appointmentId, AppointmentStatus status) {
        safely(() -> {
            Appt a = appt(appointmentId);
            if (a == null) return;
            String what = "Votre rendez-vous " + a.reference + " (" + a.service + ", " + a.date.format(DAY)
                    + " à " + a.time.format(TIME) + ")";
            String text = switch (status) {
                case CONFIRMED -> what + " est confirmé.";
                case CANCELLED -> what + " a été annulé par le service.";
                case DONE -> what + " est terminé. Merci de votre visite.";
                case ABSENT -> what + " : vous avez été noté absent.";
                default -> null;
            };
            if (text == null) return;
            // a confirmation carries the service's "what to bring" instructions
            String detail = null;
            if (status == AppointmentStatus.CONFIRMED) {
                model.ServiceRules r = new ServiceSettingsDao().rules(a.serviceId);
                if (r.hasInstructions()) detail = r.instructions().strip();
            }
            String target = "mine";
            if (status == AppointmentStatus.DONE) {                  // a click opens "Donner mon avis"
                target = "rate:" + appointmentId;
                detail = "Donnez votre avis : cliquez ici pour noter ce rendez-vous (1 à 5 étoiles).";
            }
            insert(a.studentId, Notification.APPOINTMENT, text, target, detail);
        });
    }

    /**
     * Reminders of this student's coming appointments: each pending or confirmed appointment that starts in
     * the next 24 hours gets one notification "Rappel : …", with its place and the service's instructions.
     * Called while the student's window is open (every refresh); the reminder_sent flag is set in the same
     * statement that claims it, so two open windows never send it twice. Returns the number sent.
     */
    public int sendDueReminders(int studentId) {
        int sent = 0;
        String due = "SELECT a.id, a.reference, s.name, a.appt_date, a.start_time, s.location, s.id "
                   + "FROM appointments a JOIN services s ON s.id = a.service_id "
                   + "WHERE a.student_id = ? AND a.reminder_sent = FALSE AND a.status IN ('PENDING','CONFIRMED') "
                   + "AND TIMESTAMP(a.appt_date, a.start_time) > NOW() "
                   + "AND TIMESTAMP(a.appt_date, a.start_time) <= NOW() + INTERVAL 24 HOUR";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(due)) {
            ps.setInt(1, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int id = rs.getInt(1);
                    try (PreparedStatement claim = c.prepareStatement(
                            "UPDATE appointments SET reminder_sent = TRUE WHERE id = ? AND reminder_sent = FALSE")) {
                        claim.setInt(1, id);
                        if (claim.executeUpdate() == 0) continue;      // another window sent it just now
                    }
                    String text = reminderText(rs.getString(2), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getTime(5).toLocalTime());
                    insert(studentId, Notification.REMINDER, text, "mine", reminderDetail(rs.getString(6), rs.getInt(7)));
                    sent++;
                }
            }
        } catch (SQLException ex) {
            System.err.println("Reminders not sent (run database/reminders.sql): " + ex.getMessage());
        }
        return sent;
    }

    /** A reminder written for one student: the stored French sentence and its detail lines (place...). */
    public record Reminder(int studentId, int appointmentId, String text, String detail) {}

    /**
     * The phone reminder 2 hours before: every pending or confirmed appointment (of every student) that
     * starts in the next 2 hours and has not had it yet gets one notification "Rappel : …" in the app, and
     * is returned so the phone server can also send it to the student's phones (Web Push). The flag is set
     * in the statement that claims it, so it is sent once; the day-before reminder is then not needed any
     * more (marked as sent too). Called every minute by the phone server. Needs database/push.sql.
     */
    public List<Reminder> sendTwoHourReminders() throws SQLException {
        List<Reminder> out = new ArrayList<>();
        String due = "SELECT a.id, a.reference, s.name, a.appt_date, a.start_time, s.location, s.id, a.student_id "
                   + "FROM appointments a JOIN services s ON s.id = a.service_id "
                   + "WHERE a.reminder_2h_sent = FALSE AND a.status IN ('PENDING','CONFIRMED') "
                   + "AND TIMESTAMP(a.appt_date, a.start_time) > NOW() "
                   + "AND TIMESTAMP(a.appt_date, a.start_time) <= NOW() + INTERVAL 2 HOUR";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(due); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                int id = rs.getInt(1);
                try (PreparedStatement claim = c.prepareStatement(
                        "UPDATE appointments SET reminder_2h_sent = TRUE, reminder_sent = TRUE WHERE id = ? AND reminder_2h_sent = FALSE")) {
                    claim.setInt(1, id);
                    if (claim.executeUpdate() == 0) continue;
                }
                String text = reminderText(rs.getString(2), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getTime(5).toLocalTime());
                String detail = reminderDetail(rs.getString(6), rs.getInt(7));
                int student = rs.getInt(8);
                insert(student, Notification.REMINDER, text, "mine", detail);
                out.add(new Reminder(student, id, text, detail));
            }
        }
        return out;
    }

    /** "Rappel : votre rendez-vous RDV-0032 (Scolarité) est aujourd'hui à 11:00." (or "demain, le …"). */
    static String reminderText(String reference, String service, LocalDate day, LocalTime time) {
        String when = day.equals(LocalDate.now())
                ? "aujourd'hui à " + time.format(TIME)
                : "demain, le " + day.format(DAY) + " à " + time.format(TIME);
        return "Rappel : votre rendez-vous " + reference + " (" + service + ") est " + when + ".";
    }

    /** "Lieu : …" and the service's instructions, one per line (null when there is nothing). */
    private static String reminderDetail(String location, int serviceId) throws SQLException {
        StringBuilder detail = new StringBuilder();
        if (location != null) detail.append("Lieu : ").append(location);
        model.ServiceRules r = new ServiceSettingsDao().rules(serviceId);
        if (r.hasInstructions()) detail.append(detail.length() > 0 ? "\n" : "").append(r.instructions().strip());
        return detail.length() == 0 ? null : detail.toString();
    }

    public void appointmentRescheduled(int appointmentId) {
        safely(() -> {
            Appt a = appt(appointmentId);
            if (a == null) return;
            insert(a.studentId, Notification.APPOINTMENT, "Votre rendez-vous " + a.reference + " (" + a.service
                    + ") est reporté au " + a.date.format(DAY) + " à " + a.time.format(TIME) + ".", "mine");
        });
    }

    /** IN_REVIEW, ACCEPTED and REJECTED tell the student; the reply is quoted when there is one. */
    public void requestAnswered(int requestId, RequestStatus status, String response) {
        safely(() -> {
            String sql = "SELECT student_id, subject FROM requests WHERE id = ?";
            int studentId;
            String subject;
            try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setInt(1, requestId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return;
                    studentId = rs.getInt(1);
                    subject = rs.getString(2);
                }
            }
            String what = "Votre demande « " + subject + " »";
            String text = switch (status) {
                case IN_REVIEW -> what + " est en cours d'examen.";
                case ACCEPTED -> what + " a été acceptée.";
                case REJECTED -> what + " a été refusée.";
                default -> null;
            };
            if (text == null) return;
            if (response != null && !response.isBlank()) text += " Réponse : " + response.strip();
            insert(studentId, Notification.REQUEST, text, "help");
        });
    }

    // =====================================================================
    // Events: new account -> the administrators
    // =====================================================================
    public void studentRegistered(String fullName, String email) {
        safely(() -> {
            String sql = "INSERT INTO notifications (user_id, kind, message, target) "
                       + "SELECT id, ?, ?, 'users' FROM users WHERE role = 'ADMIN' AND active = 1";
            try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, Notification.ACCOUNT);
                ps.setString(2, fit("Nouveau compte étudiant : " + fullName + " (" + email + ")."));
                ps.executeUpdate();
            }
        });
    }

    // =====================================================================
    // Helpers
    // =====================================================================
    private interface Job { void run() throws SQLException; }

    private static void safely(Job job) {
        try {
            job.run();
        } catch (SQLException ex) {
            System.err.println("Notification not written: " + ex.getMessage());
        }
    }

    private void insert(int userId, String kind, String message, String target) throws SQLException {
        insert(userId, kind, message, target, null);
    }

    /** {@code detail}: a longer text shown under the message (null = none). */
    private void insert(int userId, String kind, String message, String target, String detail) throws SQLException {
        String sql = "INSERT INTO notifications (user_id, kind, message, target, detail) VALUES (?, ?, ?, ?, ?)";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.setString(2, kind);
            ps.setString(3, fit(message));
            ps.setString(4, target);
            ps.setString(5, detail);
            ps.executeUpdate();
        }
    }

    /**
     * One row per active manager of the service who wants this kind of event, in a single statement.
     * {@code preference} is the users column that holds the manager's choice (notify_bookings...).
     */
    private void toManagers(int serviceId, String kind, String message, String target, String preference) throws SQLException {
        if (!preference.matches("notify_(bookings|cancellations|requests)")) throw new IllegalArgumentException(preference);
        // the service's managers, and the managers of the department the service belongs to
        String sql = "INSERT INTO notifications (user_id, kind, message, target) "
                   + "SELECT id, ?, ?, ? FROM users WHERE active = 1 AND " + preference + " = 1 AND "
                   + "((role = 'MANAGER' AND service_id = ?) OR (role = 'DEPT_MANAGER' AND department_id IS NOT NULL "
                   + "AND department_id = (SELECT department_id FROM services WHERE id = ?)))";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, kind);
            ps.setString(2, fit(message));
            ps.setString(3, target);
            ps.setInt(4, serviceId);
            ps.setInt(5, serviceId);
            ps.executeUpdate();
        }
    }

    /** The column holds 255 characters: longer texts end with "…". */
    private static String fit(String s) {
        return s.length() <= 255 ? s : s.substring(0, 254) + "…";
    }

    private record Appt(String reference, int studentId, String student, int serviceId, String service,
                        LocalDate date, LocalTime time) {}

    private Appt appt(int id) throws SQLException {
        String sql = "SELECT a.reference, a.student_id, u.full_name, a.service_id, s.name, a.appt_date, a.start_time "
                   + "FROM appointments a JOIN users u ON u.id = a.student_id JOIN services s ON s.id = a.service_id "
                   + "WHERE a.id = ?";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new Appt(rs.getString(1), rs.getInt(2), rs.getString(3), rs.getInt(4), rs.getString(5),
                        rs.getDate(6).toLocalDate(), rs.getTime(7).toLocalTime());
            }
        }
    }

    private String userName(int userId) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("SELECT full_name FROM users WHERE id = ?")) {
            ps.setInt(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : "Un étudiant";
            }
        }
    }
}
