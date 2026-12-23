package ui.common;

import model.Appointment;
import model.AppointmentStatus;
import model.Service;
import model.ServiceRules;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Ajouter à mon calendrier (.ics)")
class CalendarFileTest {
    private static final Appointment A = new Appointment(31, "RDV-0031", 1, "Said Abdennour", 1, "Scolarité",
            LocalDate.of(2026, 12, 14), LocalTime.of(9, 30), 30, "Attestation, urgente; merci", AppointmentStatus.CONFIRMED);
    private static final Service S = new Service(1, "Scolarité", "", 30, "Bloc A, bureau 12", true, null);
    private static final ServiceRules R = new ServiceRules(1, 30, 0, 3, 24, false,
            "Apporter la carte d'étudiant et une photo d'identité récente, avec le reçu d'inscription de cette année.");
    private static final String ICS = CalendarFile.ics(A, S, R, ZonedDateTime.of(2026, 12, 10, 12, 0, 0, 0, CalendarFile.ORAN));

    @Test
    void theTimeIsConvertedFromOranToUtc() {
        assertTrue(ICS.contains("DTSTART:20261214T083000Z\r\n"), "09:30 in Oran (UTC+1) = 08:30 UTC");
        assertTrue(ICS.contains("DTEND:20261214T090000Z\r\n"), "30 minutes later");
    }

    @Test
    void itIsAValidCalendarWithTwoReminders() {
        assertTrue(ICS.startsWith("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n"));
        assertTrue(ICS.endsWith("END:VEVENT\r\nEND:VCALENDAR\r\n"));
        assertTrue(ICS.contains("UID:RDV-0031-31@rdv-usto\r\n"));
        assertTrue(ICS.contains("TRIGGER:-P1D\r\n"), "the day before");
        assertTrue(ICS.contains("TRIGGER:-PT1H\r\n"), "one hour before");
        assertTrue(ICS.contains("LOCATION:Bloc A\\, bureau 12\r\n"), "commas are escaped");
    }

    @Test
    void longLinesAreFoldedAt75Bytes() {
        for (String line : ICS.split("\r\n")) {
            assertTrue(line.getBytes(StandardCharsets.UTF_8).length <= 75, "too long: " + line);
        }
        String unfolded = ICS.replace("\r\n ", "");
        assertTrue(unfolded.contains("Attestation\\, urgente\\; merci"), "semicolons and commas escaped, text intact after unfolding");
        assertTrue(unfolded.contains("photo d'identité récente"), "accents kept across a fold");
    }
}
