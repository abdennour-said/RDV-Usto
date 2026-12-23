package dao;

import model.Notification;
import model.Role;
import model.Ticket;
import model.TicketCategory;
import model.TicketMessage;
import model.TicketStatus;
import model.User;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Help requests ("tickets") between students and the support team, and what a support member may do on
 * a student's account.
 *
 * Who may do what is checked here, not trusted to the screens: a student only reads and answers their own
 * requests and never sees the support team's internal notes; the account actions (temporary password,
 * unlock) only touch STUDENT accounts, never a manager or an administrator; support may look at a
 * student's account only while that student allows it on an open request. Every account action and every
 * look at an account is written to the audit log and to the account's activity.
 */
public class SupportDao {
    private final NotificationDao notifications = new NotificationDao();
    private final AuditDao audit = new AuditDao();
    private final AccountEventDao events = new AccountEventDao();

    private static final String BASE =
        "SELECT t.id, t.student_id, s.full_name AS student_name, s.email AS student_email, t.subject, t.category, "
      + "t.status, t.assigned_to, a.full_name AS assigned_name, t.from_assistant, t.transcript, t.created_at, t.updated_at, "
      + "t.consent, ts.name AS transferred_service, t.transferred_request_id, "
      + "(SELECT COUNT(*) FROM support_messages m WHERE m.ticket_id = t.id AND m.internal = FALSE) AS messages, "
      + "COALESCE((SELECT m.author_id = t.student_id FROM support_messages m WHERE m.ticket_id = t.id AND m.internal = FALSE "
      + "          ORDER BY m.created_at DESC, m.id DESC LIMIT 1), TRUE) AS last_from_student "
      + "FROM support_tickets t "
      + "JOIN users s ON s.id = t.student_id "
      + "LEFT JOIN users a ON a.id = t.assigned_to "
      + "LEFT JOIN services ts ON ts.id = t.transferred_service_id ";

    // =====================================================================
    // Tickets
    // =====================================================================
    public int create(int studentId, String subject, TicketCategory category, String body, String transcript) throws SQLException {
        return create(studentId, subject, category, body, transcript, false);
    }

    /**
     * A student's new request with its first message; {@code transcript} is the assistant conversation
     * ("Parler au support"), null otherwise; {@code consent}: support may look at the account while it is
     * open. Every support member is told. Returns the request's id.
     */
    public int create(int studentId, String subject, TicketCategory category, String body, String transcript,
                      boolean consent) throws SQLException {
        subject = clip(subject.strip(), 150);
        int id;
        try (Connection c = Db.get()) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO support_tickets (student_id, subject, category, from_assistant, transcript, consent) "
                        + "SELECT id, ?, ?, ?, ?, ? FROM users WHERE id = ? AND role = 'STUDENT'", Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, subject);
                    ps.setString(2, category.name());
                    ps.setBoolean(3, transcript != null);
                    ps.setString(4, transcript);
                    ps.setBoolean(5, consent);
                    ps.setInt(6, studentId);
                    if (ps.executeUpdate() == 0) throw new SQLException("Only a student can ask the support team.");
                    try (ResultSet rs = ps.getGeneratedKeys()) {
                        rs.next();
                        id = rs.getInt(1);
                    }
                }
                addMessage(c, id, studentId, body, false);
                c.commit();
            } catch (SQLException ex) {
                c.rollback();
                throw ex;
            }
        }
        String name = userName(studentId);
        toSupport("Nouvelle demande d'aide " + Ticket.reference(id) + " de " + name + " : « " + subject + " ».");
        return id;
    }

    /** Every request, solved ones last, newest activity first. */
    public List<Ticket> all() throws SQLException {
        return query(BASE + "ORDER BY t.status = 'RESOLVED', t.updated_at DESC");
    }

    /** One student's own requests, newest activity first. */
    public List<Ticket> forStudent(int studentId) throws SQLException {
        return query(BASE + "WHERE t.student_id = ? ORDER BY t.updated_at DESC", studentId);
    }

    /** The request, or null when it does not exist or {@code reader} may not see it. */
    public Ticket find(int id, User reader) throws SQLException {
        List<Ticket> list = query(BASE + "WHERE t.id = ?", id);
        if (list.isEmpty()) return null;
        Ticket t = list.get(0);
        return canSee(reader, t) ? t : null;
    }

    /** The messages; a student never receives the internal notes. */
    public List<TicketMessage> messages(int ticketId, User reader) throws SQLException {
        if (find(ticketId, reader) == null) return List.of();
        String sql = "SELECT m.id, m.author_id, u.full_name, u.role, m.body, m.created_at, m.internal FROM support_messages m "
                   + "JOIN users u ON u.id = m.author_id WHERE m.ticket_id = ? "
                   + (reader.role() == Role.SUPPORT ? "" : "AND m.internal = FALSE ")
                   + "ORDER BY m.created_at, m.id";
        List<TicketMessage> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, ticketId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new TicketMessage(rs.getInt(1), rs.getInt(2), rs.getString(3), !"STUDENT".equals(rs.getString(4)),
                            rs.getString(5), rs.getTimestamp(6).toLocalDateTime(), rs.getBoolean(7)));
                }
            }
        }
        return list;
    }

    public void reply(int ticketId, User author, String body) throws SQLException { reply(ticketId, author, body, false); }

    /**
     * A new message. From support: the request is taken by that member (if nobody had it) and waits for the
     * student, who is told. From the student: the request goes back to support (a solved one is reopened).
     * {@code internal} (support only): a note for the team; nothing changes and the student is not told.
     */
    public void reply(int ticketId, User author, String body, boolean internal) throws SQLException {
        Ticket t = find(ticketId, author);
        if (t == null) throw new SQLException("Request not found.");
        boolean support = author.role() == Role.SUPPORT;
        if (internal && !support) throw new SQLException("Only the support team writes internal notes.");
        if (internal) {
            try (Connection c = Db.get()) {
                addMessage(c, ticketId, author.id(), body, true);
            }
            return;
        }
        try (Connection c = Db.get()) {
            c.setAutoCommit(false);
            try {
                addMessage(c, ticketId, author.id(), body, false);
                String sql = support
                        ? "UPDATE support_tickets SET status = 'WAITING', assigned_to = COALESCE(assigned_to, ?), "
                          + "resolved_at = NULL, updated_at = NOW() WHERE id = ?"
                        : "UPDATE support_tickets SET status = IF(assigned_to IS NULL, 'NEW', 'IN_PROGRESS'), "
                          + "resolved_at = NULL, updated_at = NOW() WHERE id = ? AND student_id = ?";
                try (PreparedStatement ps = c.prepareStatement(sql)) {
                    if (support) {
                        ps.setInt(1, author.id());
                        ps.setInt(2, ticketId);
                    } else {
                        ps.setInt(1, ticketId);
                        ps.setInt(2, author.id());
                    }
                    ps.executeUpdate();
                }
                c.commit();
            } catch (SQLException ex) {
                c.rollback();
                throw ex;
            }
        }
        if (support) {
            notifyStudent(t.studentId(), "Le support a répondu à votre demande d'aide " + t.reference() + " « " + t.subject() + " ».");
        } else if (t.assignedTo() != null) {
            notifyUser(t.assignedTo(), t.studentName() + " a répondu à la demande d'aide " + t.reference() + ".", "tickets");
        } else {
            toSupport(t.studentName() + " a répondu à la demande d'aide " + t.reference() + ".");
        }
    }

    /** "Prendre en charge": this member handles the request from now on. */
    public void take(int ticketId, User member) throws SQLException {
        requireSupport(member);
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE support_tickets SET assigned_to = ?, status = IF(status = 'NEW', 'IN_PROGRESS', status), "
                + "updated_at = NOW() WHERE id = ?")) {
            ps.setInt(1, member.id());
            ps.setInt(2, ticketId);
            ps.executeUpdate();
        }
    }

    /** A new status set by support; "Résolue" tells the student. */
    public void setStatus(int ticketId, TicketStatus status, User member) throws SQLException {
        requireSupport(member);
        Ticket t = find(ticketId, member);
        if (t == null || t.status() == status) return;
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE support_tickets SET status = ?, assigned_to = COALESCE(assigned_to, ?), updated_at = NOW(), "
                + "resolved_at = IF(? = 'RESOLVED', NOW(), NULL) WHERE id = ?")) {
            ps.setString(1, status.name());
            ps.setInt(2, member.id());
            ps.setString(3, status.name());
            ps.setInt(4, ticketId);
            ps.executeUpdate();
        }
        if (status == TicketStatus.RESOLVED) {
            notifyStudent(t.studentId(), "Votre demande d'aide " + t.reference() + " « " + t.subject() + " » est résolue.");
        }
    }

    /** Requests still waiting for support (new, or being handled). */
    public int waitingForSupport() throws SQLException {
        String sql = "SELECT COUNT(*) FROM support_tickets t WHERE t.status IN ('NEW', 'IN_PROGRESS')";
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }

    // =====================================================================
    // Transfer to a service
    // =====================================================================
    /**
     * "Transférer au service": the problem belongs to a service (a document, a grade, a decision). A request
     * in the student's name is sent to that service (its managers are told, it appears in the student's
     * "Aide › Mes demandes"), the student is told in the conversation, and the help request is closed.
     * Returns the new service request's id.
     */
    public int transfer(int ticketId, User member, int serviceId, String serviceName, String messageForService) throws SQLException {
        requireSupport(member);
        Ticket t = find(ticketId, member);
        if (t == null) throw new SQLException("Request not found.");
        if (t.transferredRequestId() != null) throw new SQLException("Already transferred.");
        String text = messageForService == null || messageForService.isBlank() ? t.subject() : messageForService.strip();
        int requestId = new RequestDao().createReturningId(t.studentId(), serviceId, clip(t.subject(), 150),
                text + "\n\n— Transmis par le support (" + member.fullName() + "), demande d'aide " + t.reference() + ".");
        try (Connection c = Db.get()) {
            c.setAutoCommit(false);
            try {
                addMessage(c, ticketId, member.id(), "Votre demande a été transmise au service « " + serviceName + " », qui va vous "
                        + "répondre. Vous suivrez sa réponse dans Aide › Mes demandes et dans vos notifications.", false);
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE support_tickets SET transferred_service_id = ?, transferred_request_id = ?, status = 'RESOLVED', "
                        + "assigned_to = COALESCE(assigned_to, ?), resolved_at = NOW(), updated_at = NOW() WHERE id = ?")) {
                    ps.setInt(1, serviceId);
                    ps.setInt(2, requestId);
                    ps.setInt(3, member.id());
                    ps.setInt(4, ticketId);
                    ps.executeUpdate();
                }
                c.commit();
            } catch (SQLException ex) {
                c.rollback();
                throw ex;
            }
        }
        notifyStudent(t.studentId(), "Votre demande d'aide " + t.reference() + " a été transmise au service " + serviceName + ".");
        log(member, "Support : demande d'aide " + t.reference() + " transmise au service " + serviceName);
        return requestId;
    }

    // =====================================================================
    // Consent and the read-only view of a student's account
    // =====================================================================
    /** The student allows (or no longer allows) support to look at their account for this request. */
    public void setConsent(int ticketId, User student, boolean consent) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE support_tickets SET consent = ? WHERE id = ? AND student_id = ?")) {
            ps.setBoolean(1, consent);
            ps.setInt(2, ticketId);
            ps.setInt(3, student.id());
            if (ps.executeUpdate() == 0) throw new SQLException("Request not found.");
        }
    }

    /** The open request on which the student allowed support to look at their account; null: not allowed. */
    public Ticket consentingTicket(int studentId) throws SQLException {
        List<Ticket> list = query(BASE + "WHERE t.student_id = ? AND t.consent = TRUE AND t.status <> 'RESOLVED' "
                + "ORDER BY t.updated_at DESC LIMIT 1", studentId);
        return list.isEmpty() ? null : list.get(0);
    }

    /**
     * Opens the read-only view of a student's account: refused without the student's consent on an open
     * request. The visit is written to the audit log and the account's activity, and the student is told.
     * Returns the request it was allowed by.
     */
    public Ticket openAccountView(int studentId, User member) throws SQLException {
        requireSupport(member);
        Ticket t = consentingTicket(studentId);
        if (t == null) throw new SQLException("The student has not allowed it.");
        events.record(studentId, AccountEventDao.ACCOUNT_VIEWED, member.id(), t.reference());
        log(member, "Support : consultation du compte de " + t.studentName() + " (demande d'aide " + t.reference() + ")");
        notifyStudent(studentId, member.fullName() + " (support) a consulté votre compte pour votre demande d'aide " + t.reference() + ".");
        return t;
    }

    // =====================================================================
    // Looking up a student
    // =====================================================================
    /** A student's account as support sees it. */
    public record StudentFile(int id, String fullName, String email, String studentNumber, String faculty,
                              String studyLevel, String phone, boolean active, LocalDateTime lockedUntil,
                              boolean mustChangePassword) {
        public boolean locked() { return lockedUntil != null && lockedUntil.isAfter(LocalDateTime.now()); }
    }

    private static final String STUDENT = "SELECT u.id, u.full_name, u.email, u.student_number, u.faculty, u.study_level, "
            + "u.phone, u.active, u.locked_until, u.must_change_password FROM users u WHERE u.role = 'STUDENT' ";

    /** Students whose name, e-mail, student number or appointment reference contains {@code text}. */
    public List<StudentFile> searchStudents(String text) throws SQLException {
        String q = text == null ? "" : text.strip();
        if (q.length() < 2) return List.of();
        String like = "%" + q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        String sql = STUDENT + "AND (u.full_name LIKE ? OR u.email LIKE ? OR u.student_number LIKE ? "
                + "OR u.id IN (SELECT a.student_id FROM appointments a WHERE a.reference LIKE ?)) "
                + "ORDER BY u.full_name LIMIT 30";
        List<StudentFile> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 1; i <= 4; i++) ps.setString(i, like);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(file(rs));
            }
        }
        return list;
    }

    public StudentFile student(int id) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(STUDENT + "AND u.id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? file(rs) : null;
            }
        }
    }

    private static StudentFile file(ResultSet rs) throws SQLException {
        Timestamp locked = rs.getTimestamp("locked_until");
        return new StudentFile(rs.getInt("id"), rs.getString("full_name"), rs.getString("email"), rs.getString("student_number"),
                rs.getString("faculty"), rs.getString("study_level"), rs.getString("phone"), rs.getBoolean("active"),
                locked == null ? null : locked.toLocalDateTime(), rs.getBoolean("must_change_password"));
    }

    // =====================================================================
    // Activity timeline
    // =====================================================================
    /** What a line of the timeline is about (the support member filters on it). */
    public enum ActivityKind { ACCOUNT, APPOINTMENT, NOTIFICATION, SUPPORT }

    /**
     * One line of a student's activity. {@code text} is a French pattern with {0}, {1}… ({@code args}),
     * translated by the screen; for a notification it is the stored sentence itself. {@code warning}: a
     * line worth noticing (wrong password, lock, absence, cancellation). {@code actor}: the staff member
     * who did it, null when it was the student or the application.
     */
    public record Activity(LocalDateTime when, ActivityKind kind, String text, Object[] args, boolean warning, String actor,
                           boolean storedSentence) {}

    /** The newest {@code limit} events of a student's account, newest first, from every source. */
    public List<Activity> activity(int studentId, int limit) throws SQLException {
        List<Activity> list = new ArrayList<>();
        try (Connection c = Db.get()) {
            // sign-ins, wrong passwords, locks, password changes, support visits
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT e.created_at, e.kind, e.detail, a.full_name FROM account_events e LEFT JOIN users a ON a.id = e.actor_id "
                    + "WHERE e.user_id = ? ORDER BY e.created_at DESC, e.id DESC LIMIT ?")) {
                ps.setInt(1, studentId);
                ps.setInt(2, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String kind = rs.getString(2), detail = rs.getString(3);
                        String text = switch (kind) {
                            case AccountEventDao.LOGIN -> "Connexion réussie";
                            case AccountEventDao.LOGIN_FAILED -> "Mot de passe erroné";
                            case AccountEventDao.LOCKED -> "Compte bloqué après trop de mots de passe erronés";
                            case AccountEventDao.LOGIN_BLOCKED -> "Tentative de connexion pendant le blocage";
                            case AccountEventDao.PASSWORD_CHANGED -> "Mot de passe changé par l'étudiant";
                            case AccountEventDao.PASSWORD_RESET -> "Mot de passe temporaire donné";
                            case AccountEventDao.UNLOCKED -> "Compte débloqué";
                            case AccountEventDao.ACCOUNT_VIEWED -> "Compte consulté par le support (demande {0})";
                            case AccountEventDao.LOGIN_TOUCH_ID -> "Connexion réussie avec Touch ID";
                            case AccountEventDao.TOUCH_ID_ON -> "Touch ID activé sur {0}";
                            case AccountEventDao.TOUCH_ID_OFF -> "Touch ID désactivé sur {0}";
                            default -> kind;
                        };
                        boolean warning = kind.equals(AccountEventDao.LOGIN_FAILED) || kind.equals(AccountEventDao.LOCKED)
                                || kind.equals(AccountEventDao.LOGIN_BLOCKED);
                        list.add(new Activity(time(rs, 1), ActivityKind.ACCOUNT, text, new Object[]{detail == null ? "" : detail},
                                warning, rs.getString(4), false));
                    }
                }
            }
            // appointments taken (with their status today)
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT a.created_at, a.reference, s.name, a.appt_date, a.start_time, a.status FROM appointments a "
                    + "JOIN services s ON s.id = a.service_id WHERE a.student_id = ? ORDER BY a.created_at DESC LIMIT ?")) {
                ps.setInt(1, studentId);
                ps.setInt(2, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String status = rs.getString(6);
                        list.add(new Activity(time(rs, 1), ActivityKind.APPOINTMENT, "Rendez-vous {0} pris : {1}, le {2} à {3} ({4})",
                                new Object[]{rs.getString(2), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getTime(5).toLocalTime(),
                                        model.AppointmentStatus.valueOf(status)},
                                status.equals("ABSENT") || status.equals("CANCELLED"), null, false));
                    }
                }
            }
            // what the application told the student
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT created_at, message, read_at FROM notifications WHERE user_id = ? ORDER BY created_at DESC LIMIT ?")) {
                ps.setInt(1, studentId);
                ps.setInt(2, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(new Activity(time(rs, 1), ActivityKind.NOTIFICATION, rs.getString(2), new Object[0],
                                false, null, true));
                    }
                }
            }
            // help requests and requests written to services
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT created_at, id, subject FROM support_tickets WHERE student_id = ? ORDER BY created_at DESC LIMIT ?")) {
                ps.setInt(1, studentId);
                ps.setInt(2, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(new Activity(time(rs, 1), ActivityKind.SUPPORT, "Demande d'aide {0} envoyée : « {1} »",
                                new Object[]{Ticket.reference(rs.getInt(2)), rs.getString(3)}, false, null, false));
                    }
                }
            }
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT r.created_at, s.name, r.subject FROM requests r JOIN services s ON s.id = r.service_id "
                    + "WHERE r.student_id = ? ORDER BY r.created_at DESC LIMIT ?")) {
                ps.setInt(1, studentId);
                ps.setInt(2, limit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(new Activity(time(rs, 1), ActivityKind.SUPPORT, "Demande écrite au service {0} : « {1} »",
                                new Object[]{rs.getString(2), rs.getString(3)}, false, null, false));
                    }
                }
            }
        }
        list.sort(Comparator.comparing(Activity::when).reversed());
        return list.size() > limit ? new ArrayList<>(list.subList(0, limit)) : list;
    }

    private static LocalDateTime time(ResultSet rs, int column) throws SQLException {
        Timestamp t = rs.getTimestamp(column);
        return t == null ? LocalDateTime.MIN : t.toLocalDateTime();
    }

    // =====================================================================
    // Account actions (students only)
    // =====================================================================
    /** A temporary password for a student (shown once to the support member); null if not a student. */
    public String resetStudentPassword(int studentId, User member) throws SQLException {
        requireSupport(member);
        StudentFile s = student(studentId);
        if (s == null) return null;
        String temp = new AdminDao().resetToTemporary(studentId);
        if (temp != null) {
            events.record(studentId, AccountEventDao.PASSWORD_RESET, member.id(), null);
            log(member, "Support : mot de passe temporaire donné à " + s.fullName());
        }
        return temp;
    }

    /** Lifts the lock after too many wrong passwords. */
    public boolean unlockStudent(int studentId, User member) throws SQLException {
        requireSupport(member);
        StudentFile s = student(studentId);
        if (s == null) return false;
        new AdminDao().unlock(studentId);
        events.record(studentId, AccountEventDao.UNLOCKED, member.id(), null);
        log(member, "Support : compte débloqué : " + s.fullName());
        return true;
    }

    /** Sends the appointment's receipt again: the student gets a notification that opens the PDF. */
    public void resendReceipt(int appointmentId, User member) throws SQLException {
        requireSupport(member);
        model.Appointment a = new AppointmentDao().findById(appointmentId);
        if (a == null) return;
        notifications.appointmentReceipt(appointmentId);
        log(member, "Support : justificatif renvoyé : " + a.reference() + " (" + a.studentName() + ")");
    }

    // =====================================================================
    // Appointments for a student who calls or comes to the desk
    // =====================================================================
    private static final java.time.format.DateTimeFormatter DAY = java.time.format.DateTimeFormatter.ofPattern("dd/MM");
    private static final java.time.format.DateTimeFormatter TIME = java.time.format.DateTimeFormatter.ofPattern("HH:mm");

    /**
     * Support books for the student (same rules as a student's own booking: open hours, limits, notice).
     * The student gets the receipt and a notification saying who booked; the audit log keeps it. Returns the reference.
     */
    public String bookFor(User member, int studentId, int serviceId, java.time.LocalDate date, java.time.LocalTime time,
                          String reason) throws SQLException {
        requireSupport(member);
        StudentFile s = student(studentId);
        if (s == null) throw new SQLException("Not a student.");
        model.Service service = new ServiceDao().findById(serviceId);
        if (service == null) throw new SQLException("No such service.");
        String why = reason == null || reason.isBlank() ? "Pris par le support" : reason.strip();
        String ref = new AppointmentDao().create(studentId, serviceId, date, time, service.durationMin(), why,
                "Pris par le support (" + member.fullName() + ")");
        notifyUser(studentId, member.fullName() + " (support) a pris pour vous le rendez-vous " + ref + " (" + service.name()
                + ", " + date.format(DAY) + " à " + time.format(TIME) + ").", "mine");
        log(member, "Support : rendez-vous " + ref + " pris pour " + s.fullName() + " (" + service.name() + ", "
                + date.format(DAY) + " à " + time.format(TIME) + ")");
        return ref;
    }

    /** Support moves the student's appointment (pending or confirmed); the student is told by the usual "reporté" notification. */
    public void moveFor(User member, int appointmentId, java.time.LocalDate date, java.time.LocalTime time) throws SQLException {
        requireSupport(member);
        model.Appointment a = upcomingOfStudent(appointmentId);
        if (new AppointmentDao().reschedule(appointmentId, date, time) == 0)
            throw new BookingRuleException(model.Text.translate("Ce rendez-vous ne peut plus être déplacé."));
        log(member, "Support : rendez-vous " + a.reference() + " de " + a.studentName() + " déplacé au "
                + date.format(DAY) + " à " + time.format(TIME));
    }

    /**
     * Support cancels the student's appointment at their request. The student and the service's managers are
     * told, and the first student on the waiting list for that day hears that a place is free.
     */
    public void cancelFor(User member, int appointmentId) throws SQLException {
        requireSupport(member);
        model.Appointment a = upcomingOfStudent(appointmentId);
        int n;
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "UPDATE appointments SET status = 'CANCELLED' WHERE id = ? AND status IN ('PENDING','CONFIRMED')")) {
            ps.setInt(1, appointmentId);
            n = ps.executeUpdate();
        }
        if (n == 0) throw new BookingRuleException(model.Text.translate("Ce rendez-vous ne peut plus être annulé."));
        notifyUser(a.studentId(), member.fullName() + " (support) a annulé votre rendez-vous " + a.reference() + " ("
                + a.serviceName() + ", " + a.date().format(DAY) + " à " + a.startTime().format(TIME) + ") à votre demande.", "mine");
        notifications.appointmentCancelledByStudent(appointmentId);       // the service's managers see the freed time
        new WaitingListDao().placeFreed(a.serviceId(), a.date());
        log(member, "Support : rendez-vous " + a.reference() + " de " + a.studentName() + " annulé à sa demande");
    }

    /** A student's appointment that is still to come (pending or confirmed, today or later), or a refusal. */
    private static model.Appointment upcomingOfStudent(int appointmentId) throws SQLException {
        model.Appointment a = new AppointmentDao().findById(appointmentId);
        if (a == null) throw new SQLException("No such appointment.");
        boolean open = a.status() == model.AppointmentStatus.PENDING || a.status() == model.AppointmentStatus.CONFIRMED;
        if (!open || a.date().isBefore(java.time.LocalDate.now()))
            throw new BookingRuleException(model.Text.translate("Seul un rendez-vous à venir (en attente ou confirmé) peut être modifié."));
        return a;
    }

    // =====================================================================
    // Helpers
    // =====================================================================
    private static boolean canSee(User reader, Ticket t) {
        return reader.role() == Role.SUPPORT || (reader.role() == Role.STUDENT && t.studentId() == reader.id());
    }

    private static void requireSupport(User u) throws SQLException {
        if (u.role() != Role.SUPPORT) throw new SQLException("Only for the support team.");
    }

    private static void addMessage(Connection c, int ticketId, int authorId, String body, boolean internal) throws SQLException {
        String text = body == null ? "" : body.strip();
        if (text.isEmpty()) throw new SQLException("Empty message.");
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO support_messages (ticket_id, author_id, body, internal) VALUES (?, ?, ?, ?)")) {
            ps.setInt(1, ticketId);
            ps.setInt(2, authorId);
            ps.setString(3, clip(text, 5000));
            ps.setBoolean(4, internal);
            ps.executeUpdate();
        }
    }

    private List<Ticket> query(String sql, Object... args) throws SQLException {
        List<Ticket> list = new ArrayList<>();
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int assigned = rs.getInt("assigned_to");
                    Integer assignedTo = rs.wasNull() ? null : assigned;      // read at once: wasNull() is about the last column read
                    int request = rs.getInt("transferred_request_id");
                    Integer requestId = rs.wasNull() ? null : request;
                    list.add(new Ticket(rs.getInt("id"), rs.getInt("student_id"), rs.getString("student_name"),
                            rs.getString("student_email"), rs.getString("subject"), TicketCategory.valueOf(rs.getString("category")),
                            TicketStatus.valueOf(rs.getString("status")), assignedTo,
                            rs.getString("assigned_name"), rs.getBoolean("from_assistant"), rs.getString("transcript"),
                            rs.getTimestamp("created_at").toLocalDateTime(), rs.getTimestamp("updated_at").toLocalDateTime(),
                            rs.getInt("messages"), rs.getBoolean("last_from_student"), rs.getBoolean("consent"),
                            rs.getString("transferred_service"), requestId));
                }
            }
        }
        return list;
    }

    private String userName(int id) throws SQLException {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement("SELECT full_name FROM users WHERE id = ?")) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString(1) : "?";
            }
        }
    }

    /** One notification for every active support member. */
    private void toSupport(String message) {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO notifications (user_id, kind, message, target) "
                + "SELECT id, ?, ?, 'tickets' FROM users WHERE role = 'SUPPORT' AND active = 1")) {
            ps.setString(1, Notification.SUPPORT);
            ps.setString(2, clip(message, 255));
            ps.executeUpdate();
        } catch (SQLException ex) {
            System.err.println("Notification not written: " + ex.getMessage());
        }
    }

    private void notifyStudent(int studentId, String message) { notifyUser(studentId, message, "support"); }

    private void notifyUser(int userId, String message, String target) {
        try (Connection c = Db.get(); PreparedStatement ps = c.prepareStatement(
                "INSERT INTO notifications (user_id, kind, message, target) VALUES (?, ?, ?, ?)")) {
            ps.setInt(1, userId);
            ps.setString(2, Notification.SUPPORT);
            ps.setString(3, clip(message, 255));
            ps.setString(4, target);
            ps.executeUpdate();
        } catch (SQLException ex) {
            System.err.println("Notification not written: " + ex.getMessage());
        }
    }

    private void log(User member, String action) {
        try {
            audit.log(member.id(), action);
        } catch (SQLException ex) {
            System.err.println("Audit not written: " + ex.getMessage());
        }
    }

    private static String clip(String s, int max) { return s.length() <= max ? s : s.substring(0, max - 1) + "…"; }
}
