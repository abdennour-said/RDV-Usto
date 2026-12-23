package dao;

import model.Appointment;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import testsupport.TestDatabase;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The booking rules, on the test database (rdv_usto_test): open slots, capacity, two students booking at
 * the same moment, minimum notice, maximum appointments, cancellation deadline. Each test gets a new
 * service with 30-minute appointments and new students.
 */
@DisplayName("Réservation : créneaux, capacité et règles des services")
class BookingRulesTest {
    private static final LocalTime T9 = LocalTime.of(9, 0), T930 = LocalTime.of(9, 30), T10 = LocalTime.of(10, 0), T1030 = LocalTime.of(10, 30);

    private final AvailabilityDao slots = new AvailabilityDao();
    private final AppointmentDao appointments = new AppointmentDao();
    private int service, ali, lina, omar;
    private LocalDate day;

    @BeforeAll
    static void database() throws Exception {
        TestDatabase.prepare();
    }

    @BeforeEach
    void newServiceAndStudents() throws Exception {
        service = TestDatabase.service("Service de test");
        ali = TestDatabase.student("Ali Test");
        lina = TestDatabase.student("Lina Test");
        omar = TestDatabase.student("Omar Test");
        day = LocalDate.now().plusDays(2);
        while (BookingRules.dayProblem(service, day) != null) day = day.plusDays(1);   // an open day
    }

    private String book(int student, LocalTime time) throws Exception {
        return appointments.create(student, service, day, time, 30, "Test", null);
    }

    @Test
    @DisplayName("Un créneau 9h00–10h30 propose 9h00, 9h30 et 10h00")
    void freeTimesInsideASlot() throws Exception {
        slots.add(service, day, T9, T1030, 3);
        assertEquals(List.of(T9, T930, T10), slots.findFreeTimes(service, day, 30));
    }

    @Test
    @DisplayName("Capacité : un créneau plein ne propose plus rien et refuse une réservation")
    void fullSlot() throws Exception {
        slots.add(service, day, T9, T1030, 2);
        book(ali, T9);
        assertEquals(2, slots.findFreeTimes(service, day, 30).size());
        book(lina, T930);
        assertTrue(slots.findFreeTimes(service, day, 30).isEmpty(), "the slot is full");
        BookingRuleException e = assertThrows(BookingRuleException.class, () -> book(omar, T10));
        assertTrue(e.getMessage().contains("complet"), e.getMessage());
    }

    @Test
    @DisplayName("Dernière place : deux étudiants en même temps, un seul l'obtient")
    void raceForTheLastPlace() throws Exception {
        slots.add(service, day, T9, T1030, 2);
        book(ali, T9);
        assertEquals(1, successes(race(() -> book(lina, T930), () -> book(omar, T10))));
    }

    @Test
    @DisplayName("Même heure : deux étudiants en même temps, un seul l'obtient")
    void raceForTheSameTime() throws Exception {
        slots.add(service, day, T9, T1030, 3);
        assertEquals(1, successes(race(() -> book(lina, T9), () -> book(omar, T9))));
    }

    @Test
    @DisplayName("Une heure sans créneau ouvert est refusée")
    void outsideAnySlot() throws Exception {
        slots.add(service, day, T9, T1030, 3);
        assertThrows(BookingRuleException.class, () -> book(ali, LocalTime.of(11, 0)));
    }

    @Test
    @DisplayName("Un créneau plus court qu'un rendez-vous est refusé")
    void slotTooShort() {
        assertThrows(BookingRuleException.class, () -> slots.add(service, day, T9, LocalTime.of(9, 15), 1));
    }

    @Test
    @DisplayName("Une capacité plus grande que les rendez-vous possibles est refusée")
    void capacityTooHigh() {
        assertThrows(BookingRuleException.class, () -> slots.add(service, day, T9, T1030, 5));   // only 3 fit
    }

    @Test
    @DisplayName("Délai minimum : trop tard pour réserver")
    void minimumNotice() throws Exception {
        slots.add(service, day, T9, T1030, 3);
        TestDatabase.exec("UPDATE services SET min_notice_hours = ? WHERE id = ?", 24 * 30, service);   // 30 days ahead
        assertThrows(BookingRuleException.class, () -> book(ali, T9));
    }

    @Test
    @DisplayName("Maximum de rendez-vous à venir par étudiant")
    void maximumPerStudent() throws Exception {
        slots.add(service, day, T9, T1030, 3);
        TestDatabase.exec("UPDATE services SET max_active_per_student = 1 WHERE id = ?", service);
        book(ali, T9);
        assertThrows(BookingRuleException.class, () -> book(ali, T930));
        assertNotNull(book(lina, T930), "another student can still book");
    }

    @Test
    @DisplayName("Annulation : refusée après le délai du service, acceptée sinon")
    void cancellationDeadline() throws Exception {
        slots.add(service, day, T9, T1030, 3);
        book(ali, T9);
        int id = appointments.findByStudent(ali).get(0).id();
        TestDatabase.exec("UPDATE services SET cancel_deadline_hours = ? WHERE id = ?", 24 * 30, service);
        assertThrows(BookingRuleException.class, () -> appointments.cancelByStudent(id, ali));
        TestDatabase.exec("UPDATE services SET cancel_deadline_hours = 0 WHERE id = ?", service);
        assertEquals(1, appointments.cancelByStudent(id, ali));
        assertTrue(slots.findFreeTimes(service, day, 30).contains(T9), "the cancelled time is free again");
    }

    @Test
    @DisplayName("Report vers un créneau plein refusé")
    void rescheduleIntoAFullSlot() throws Exception {
        slots.add(service, day, T9, T1030, 1);
        book(ali, T9);
        LocalDate other = day.plusDays(1);
        while (BookingRules.dayProblem(service, other) != null) other = other.plusDays(1);
        slots.add(service, other, T9, T1030, 3);
        appointments.create(lina, service, other, T9, 30, "Test", null);
        Appointment moved = appointments.findByStudent(lina).get(0);
        assertThrows(BookingRuleException.class, () -> appointments.reschedule(moved.id(), day, T930));
    }

    // ---------------------------------------------------------------------
    /** Runs the bookings at exactly the same moment; each result is a reference or "REFUSED". */
    private static List<String> race(Callable<String> a, Callable<String> b) throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<String> wa = () -> { go.await(); try { return a.call(); } catch (BookingRuleException e) { return "REFUSED"; } };
            Callable<String> wb = () -> { go.await(); try { return b.call(); } catch (BookingRuleException e) { return "REFUSED"; } };
            Future<String> fa = pool.submit(wa), fb = pool.submit(wb);
            go.countDown();
            return List.of(fa.get(), fb.get());
        } finally {
            pool.shutdown();
        }
    }

    private static long successes(List<String> results) {
        return results.stream().filter(r -> r.startsWith("RDV-")).count();
    }
}
