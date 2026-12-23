package dao;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import testsupport.TestDatabase;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Notification du justificatif après une réservation")
class ReceiptNotificationTest {

    @BeforeAll
    static void database() throws Exception {
        TestDatabase.prepare();
    }

    @Test
    @DisplayName("L'étudiant reçoit « justificatif PDF prêt », qui ouvre le PDF de ce rendez-vous")
    void studentGetsTheReceipt() throws Exception {
        int service = TestDatabase.service("Service justificatif");
        int student = TestDatabase.student("Justificatif Test");
        LocalDate day = LocalDate.now().plusDays(3);
        while (BookingRules.dayProblem(service, day) != null) day = day.plusDays(1);
        new AvailabilityDao().add(service, day, LocalTime.of(9, 0), LocalTime.of(10, 0), 2);
        String ref = new AppointmentDao().create(student, service, day, LocalTime.of(9, 0), 30, "Test", null);
        int id = Integer.parseInt(ref.replaceAll("\\D", ""));
        var mine = new NotificationDao().list(student, false, 10);
        assertEquals(1, mine.size());
        assertTrue(mine.get(0).message().contains(ref) && mine.get(0).message().contains("justificatif PDF"), mine.get(0).message());
        assertEquals("receipt:" + id, mine.get(0).target());
    }
}
