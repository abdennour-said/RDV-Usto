package dao;

import model.Appointment;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import testsupport.TestDatabase;

import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

/** The verification code of the receipt's electronic seal (test database). */
@DisplayName("Signature électronique : code de vérification du justificatif")
class ReceiptCodesTest {
    private static int service, otherService;
    private static Appointment appt;
    private static final ReceiptCodes codes = new ReceiptCodes();

    @BeforeAll
    static void oneAppointment() throws Exception {
        TestDatabase.prepare();
        service = TestDatabase.service("Service code");
        otherService = TestDatabase.service("Autre service");
        int student = TestDatabase.student("Code Test");
        LocalDate day = LocalDate.now().plusDays(4);
        while (BookingRules.dayProblem(service, day) != null) day = day.plusDays(1);
        new AvailabilityDao().add(service, day, LocalTime.of(9, 0), LocalTime.of(10, 0), 2);
        new AppointmentDao().create(student, service, day, LocalTime.of(9, 0), 30, "Test", null);
        appt = new AppointmentDao().findByStudent(student).get(0);
    }

    @Test
    @DisplayName("Le code a la forme XXXX-XXXX-XXXX et ne change pas")
    void stableFormat() throws Exception {
        String c = codes.code(appt);
        assertTrue(c.matches("[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}"), c);
        assertEquals(c, codes.code(appt));
    }

    @Test
    @DisplayName("Le code d'un vrai justificatif retrouve le rendez-vous (même tapé en minuscules sans tirets)")
    void genuineFound() throws Exception {
        String typed = codes.code(appt).toLowerCase().replace("-", " ");
        Appointment found = codes.find(typed, service);
        assertNotNull(found);
        assertEquals(appt.id(), found.id());
        assertNotNull(codes.find(codes.code(appt), null), "the administrator finds it too");
    }

    @Test
    @DisplayName("Un justificatif modifié (autre date) n'a plus le même code")
    void alteredReceipt() throws Exception {
        Appointment changed = new Appointment(appt.id(), appt.reference(), appt.studentId(), appt.studentName(), appt.serviceId(),
                appt.serviceName(), appt.date().plusDays(1), appt.startTime(), appt.durationMin(), appt.reason(), appt.status());
        assertNotEquals(codes.code(appt), codes.code(changed));
        assertNull(codes.find(codes.code(changed), service), "the code of the altered receipt matches nothing");
    }

    @Test
    @DisplayName("Le responsable d'un autre service ne le trouve pas ; un code inventé ne trouve rien")
    void scopeAndInvented() throws Exception {
        assertNull(codes.find(codes.code(appt), otherService));
        assertNull(codes.find("ABCD-EFGH-JKLM", null));
        assertNull(codes.find("trop court", null));
    }
}
