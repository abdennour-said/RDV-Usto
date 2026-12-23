package dao;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import testsupport.TestDatabase;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** The phone reminder 2 hours before an appointment (test database). */
@DisplayName("Rappel 2 heures avant un rendez-vous")
class TwoHourReminderTest {
    private final NotificationDao notifications = new NotificationDao();
    private int service, student;

    @BeforeAll
    static void database() throws Exception {
        TestDatabase.prepare();
    }

    @BeforeEach
    void newStudent() throws Exception {
        TestDatabase.exec("UPDATE appointments SET reminder_2h_sent = TRUE");   // other tests' appointments: not ours
        service = TestDatabase.service("Service rappel 2h");
        student = TestDatabase.student("Rappel Deux");
    }

    private int appointmentIn(int minutes, String status) throws Exception {
        LocalDateTime at = LocalDateTime.now().plusMinutes(minutes).truncatedTo(ChronoUnit.MINUTES);
        int id = TestDatabase.exec("INSERT INTO appointments (student_id, service_id, appt_date, start_time, duration_min, reason, status) "
                + "VALUES (?, ?, ?, ?, 30, 'Test', ?)", student, service, java.sql.Date.valueOf(at.toLocalDate()),
                java.sql.Time.valueOf(at.toLocalTime()), status);
        TestDatabase.exec("UPDATE appointments SET reference = ? WHERE id = ?", String.format("RDV-%04d", id), id);
        return id;
    }

    private List<NotificationDao.Reminder> mine() throws Exception {
        return notifications.sendTwoHourReminders().stream().filter(r -> r.studentId() == student).toList();
    }

    @Test
    @DisplayName("Un rendez-vous dans 1 h 30 reçoit le rappel, une seule fois, aussi dans l'application")
    void onceWithinTwoHours() throws Exception {
        int id = appointmentIn(90, "CONFIRMED");
        List<NotificationDao.Reminder> sent = mine();
        assertEquals(1, sent.size());
        assertEquals(id, sent.get(0).appointmentId());
        assertTrue(sent.get(0).text().startsWith("Rappel : votre rendez-vous RDV-"), sent.get(0).text());
        assertEquals(0, mine().size(), "not twice");
        assertEquals(1, notifications.list(student, false, 50).stream()
                .filter(n -> n.kind().equals(model.Notification.REMINDER)).count(), "shown in the app too");
        assertEquals(0, notifications.sendDueReminders(student), "no second reminder the day before");
    }

    @Test
    @DisplayName("Pas de rappel à 3 heures, ni pour un rendez-vous annulé ou passé")
    void notTooEarlyNorCancelledNorPast() throws Exception {
        appointmentIn(180, "CONFIRMED");
        appointmentIn(60, "CANCELLED");
        appointmentIn(-30, "CONFIRMED");
        assertEquals(0, mine().size());
    }

    @Test
    @DisplayName("Un rendez-vous reporté reçoit un nouveau rappel")
    void newReminderAfterReschedule() throws Exception {
        int id = appointmentIn(60, "PENDING");
        assertEquals(1, mine().size());
        TestDatabase.exec("INSERT INTO availabilities (service_id, slot_date, start_time, end_time, capacity, blocked) VALUES (?, ?, '00:00', '23:30', 40, FALSE)",
                service, java.sql.Date.valueOf(LocalDateTime.now().plusMinutes(100).toLocalDate()));
        LocalDateTime later = LocalDateTime.now().plusMinutes(100).truncatedTo(ChronoUnit.MINUTES);
        later = later.withMinute(later.getMinute() / 30 * 30);
        if (!later.isAfter(LocalDateTime.now().plusMinutes(61))) later = later.plusMinutes(30);
        new AppointmentDao().reschedule(id, later.toLocalDate(), later.toLocalTime());
        assertEquals(1, mine().size(), "the new time gets its own reminder");
    }
}
