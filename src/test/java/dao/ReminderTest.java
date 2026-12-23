package dao;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import testsupport.TestDatabase;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.*;

/** The reminder the day before an appointment (test database). */
@DisplayName("Rappels la veille d'un rendez-vous")
class ReminderTest {
    private final NotificationDao notifications = new NotificationDao();
    private int service, student;

    @BeforeAll
    static void database() throws Exception {
        TestDatabase.prepare();
    }

    @BeforeEach
    void newStudent() throws Exception {
        service = TestDatabase.service("Service rappel");
        student = TestDatabase.student("Rappel Test");
    }

    /** An appointment {@code hours} from now, with the given status; returns its id. */
    private int appointmentIn(int hours, String status) throws Exception {
        LocalDateTime at = LocalDateTime.now().plusHours(hours).truncatedTo(ChronoUnit.MINUTES);
        int id = TestDatabase.exec("INSERT INTO appointments (student_id, service_id, appt_date, start_time, duration_min, reason, status) "
                + "VALUES (?, ?, ?, ?, 30, 'Test', ?)", student, service, java.sql.Date.valueOf(at.toLocalDate()),
                java.sql.Time.valueOf(at.toLocalTime()), status);
        TestDatabase.exec("UPDATE appointments SET reference = ? WHERE id = ?", String.format("RDV-%04d", id), id);
        return id;
    }

    private int reminders() throws Exception {
        return notifications.list(student, false, 50).stream().filter(n -> n.kind().equals(model.Notification.REMINDER)).toList().size();
    }

    @Test
    @DisplayName("Un rendez-vous dans les 24 heures reçoit un rappel, une seule fois")
    void onceWithin24Hours() throws Exception {
        appointmentIn(5, "CONFIRMED");
        assertEquals(1, notifications.sendDueReminders(student));
        assertEquals(0, notifications.sendDueReminders(student), "not twice");
        assertEquals(1, reminders());
        String text = notifications.list(student, false, 50).get(0).message();
        assertTrue(text.startsWith("Rappel : votre rendez-vous RDV-"), text);
    }

    @Test
    @DisplayName("Pas de rappel pour un rendez-vous dans 3 jours, ni pour un rendez-vous annulé")
    void notTooEarlyNorCancelled() throws Exception {
        appointmentIn(72, "CONFIRMED");
        appointmentIn(5, "CANCELLED");
        assertEquals(0, notifications.sendDueReminders(student));
    }

    @Test
    @DisplayName("Un rendez-vous reporté reçoit un nouveau rappel")
    void newReminderAfterReschedule() throws Exception {
        int id = appointmentIn(5, "PENDING");
        assertEquals(1, notifications.sendDueReminders(student));
        TestDatabase.exec("INSERT INTO availabilities (service_id, slot_date, start_time, end_time, capacity, blocked) VALUES (?, ?, '00:00', '23:30', 40, FALSE)",
                service, java.sql.Date.valueOf(LocalDateTime.now().plusHours(8).toLocalDate()));
        LocalDateTime later = LocalDateTime.now().plusHours(8).truncatedTo(ChronoUnit.HOURS);
        new AppointmentDao().reschedule(id, later.toLocalDate(), later.toLocalTime());
        assertEquals(1, notifications.sendDueReminders(student), "the new time gets its own reminder");
    }

    @Test
    @DisplayName("Le rappel est traduit en anglais et en arabe")
    void translated() {
        String fr = "Rappel : votre rendez-vous RDV-0031 (Scolarité) est demain, le 04/12 à 10:30.";
        ui.common.I18n.set(ui.common.I18n.Language.EN);
        assertEquals("Reminder: your appointment RDV-0031 (Registrar's office) is tomorrow, 04/12 at 10:30.", ui.common.NotificationText.translate(fr));
        ui.common.I18n.set(ui.common.I18n.Language.AR);
        assertTrue(ui.common.NotificationText.translate(fr).startsWith("تذكير"));
        ui.common.I18n.set(ui.common.I18n.Language.FR);
    }
}
