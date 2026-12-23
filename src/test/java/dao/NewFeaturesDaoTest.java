package dao;

import model.AppointmentStatus;
import model.Role;
import model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import testsupport.TestDatabase;

import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Avis, liste d'attente et rendez-vous pris par le support")
class NewFeaturesDaoTest {
    private static final LocalTime T9 = LocalTime.of(9, 0), T930 = LocalTime.of(9, 30), T10 = LocalTime.of(10, 0);
    private final AppointmentDao appointments = new AppointmentDao();
    private final AvailabilityDao slots = new AvailabilityDao();
    private final WaitingListDao waiting = new WaitingListDao();
    private final RatingDao ratings = new RatingDao();
    private int service, ali, lina, omar;
    private User support;
    private LocalDate day;

    @BeforeEach
    void setUp() throws SQLException {
        TestDatabase.prepare();
        service = TestDatabase.service("Service de test");
        ali = TestDatabase.student("Ali Test");
        lina = TestDatabase.student("Lina Test");
        omar = TestDatabase.student("Omar Test");
        int s = TestDatabase.exec("INSERT INTO users (full_name, email, password_hash, role) VALUES ('Meriem Test', ?, '!test', 'SUPPORT')",
                "support." + System.nanoTime() + "@test.local");
        support = new User(s, "Meriem Test", "support@test.local", Role.SUPPORT, null);
        day = LocalDate.now().plusDays(3);
        while (BookingRules.dayProblem(service, day) != null) day = day.plusDays(1);
    }

    private static int count(String sql, Object... p) throws SQLException {
        try (var c = Db.get(); var ps = c.prepareStatement(sql)) {
            for (int i = 0; i < p.length; i++) ps.setObject(i + 1, p[i]);
            try (var rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private int idOf(String reference) throws SQLException {
        return Integer.parseInt(reference.substring(4));
    }

    // ---------- rating ----------
    @Test
    void onlyAFinishedAppointmentOfYourOwnCanBeRatedOnce() throws SQLException {
        slots.add(service, day, T9, T10, 2);
        int id = idOf(appointments.create(ali, service, day, T9, 30, "Test", null));
        assertThrows(BookingRuleException.class, () -> ratings.rate(id, ali, 5, null), "not finished yet");

        appointments.updateStatus(id, AppointmentStatus.DONE);
        assertEquals(1, count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND target = ?", ali, "rate:" + id),
                "the 'terminé' notification opens the rating window");
        assertEquals(java.util.List.of(id), ratings.unrated(ali));
        assertThrows(BookingRuleException.class, () -> ratings.rate(id, lina, 1, "pas le mien"), "another student cannot rate it");
        assertThrows(BookingRuleException.class, () -> ratings.rate(id, ali, 6, null), "6 stars do not exist");

        ratings.rate(id, ali, 4, "  Accueil rapide.  ");
        assertEquals(4, ratings.forAppointment(id).stars());
        assertEquals("Accueil rapide.", ratings.forAppointment(id).comment());
        assertTrue(ratings.unrated(ali).isEmpty());
        assertThrows(BookingRuleException.class, () -> ratings.rate(id, ali, 1, null), "once only");

        int id2 = idOf(appointments.create(lina, service, day, T930, 30, "Test", null));
        appointments.updateStatus(id2, AppointmentStatus.DONE);
        ratings.rate(id2, lina, 2, null);
        RatingDao.Summary s = ratings.summary(service);
        assertEquals(2, s.count());
        assertEquals(3.0, s.average(), 0.001);
        assertArrayEquals(new int[]{0, 1, 0, 1, 0}, s.perStar());
        assertEquals(2, s.latest().size());
    }

    // ---------- waiting list ----------
    @Test
    void whenAPlaceFreesUpTheFirstInLineIsToldAndBookingTakesThemOut() throws SQLException {
        slots.add(service, day, T9, T10, 2);
        int a = idOf(appointments.create(ali, service, day, T9, 30, "Test", null));
        appointments.create(omar, service, day, T930, 30, "Test", null);
        assertTrue(slots.findFreeTimes(service, day, 30).isEmpty(), "the day is full");

        TestDatabase.exec("UPDATE services SET max_active_per_student = 5 WHERE id = ?", service);
        assertThrows(BookingRuleException.class, () -> waiting.join(ali, service, day), "already has an appointment that day");
        waiting.join(lina, service, day);
        int other = TestDatabase.student("Sara Test");
        waiting.join(other, service, day);
        assertEquals(1, waiting.entry(lina, service, day).position());
        assertEquals(2, waiting.entry(other, service, day).position());
        assertEquals(2, waiting.waitingCount(service));

        appointments.cancelByStudent(a, ali);                          // a place frees up
        assertEquals(WaitingListDao.NOTIFIED, waiting.entry(lina, service, day).status(), "the first in line is told");
        assertEquals(1, count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND target = 'book' AND message LIKE 'Une place s''est libérée%'", lina));
        assertEquals(0, count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND target = 'book'", other), "only the first");
        assertEquals(1, waiting.entry(other, service, day).position(), "the second moves up");

        appointments.create(lina, service, day, T9, 30, "Test", null);
        assertNull(waiting.entry(lina, service, day), "booking that day takes the student out of the list");
        assertThrows(BookingRuleException.class, () -> waiting.join(lina, service, LocalDate.now().minusDays(1)), "a past day");

        assertEquals(1, waiting.leave(other, service, day));
        assertNull(waiting.entry(other, service, day));
    }

    @Test
    void aDayWithFreeTimesHasNoWaitingList() throws SQLException {
        slots.add(service, day, T9, T10, 2);
        assertThrows(BookingRuleException.class, () -> waiting.join(lina, service, day));
    }

    // ---------- support books, moves, cancels ----------
    @Test
    void supportBooksMovesAndCancelsForTheStudentAndEverythingIsLogged() throws SQLException {
        slots.add(service, day, T9, T10, 2);
        SupportDao dao = new SupportDao();
        User student = new User(lina, "Lina Test", "l@test.local", Role.STUDENT, null);
        assertThrows(SQLException.class, () -> dao.bookFor(student, lina, service, day, T9, "x"), "only support");

        String ref = dao.bookFor(support, lina, service, day, T9, "Attestation");
        int id = idOf(ref);
        assertEquals(lina, appointments.findById(id).studentId());
        assertEquals(1, count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND message LIKE '%(support) a pris pour vous%'", lina));
        assertEquals(1, count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND target = ?", lina, "receipt:" + id),
                "the student gets the receipt as for their own booking");
        assertEquals(1, count("SELECT COUNT(*) FROM audit_log WHERE user_id = ? AND action LIKE ?", support.id(), "%" + ref + " pris pour Lina Test%"));

        dao.moveFor(support, id, day, T930);
        assertEquals(T930, appointments.findById(id).startTime());
        assertEquals(1, count("SELECT COUNT(*) FROM audit_log WHERE user_id = ? AND action LIKE '%déplacé%'", support.id()));

        appointments.create(ali, service, day, T9, 30, "Test", null);
        waiting.join(omar, service, day);                              // day full: Omar waits
        dao.cancelFor(support, id);
        assertEquals(AppointmentStatus.CANCELLED, appointments.findById(id).status());
        assertEquals(1, count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND message LIKE '%(support) a annulé votre rendez-vous%'", lina));
        assertEquals(WaitingListDao.NOTIFIED, waiting.entry(omar, service, day).status(), "the freed place goes to the waiting list");
        assertThrows(BookingRuleException.class, () -> dao.cancelFor(support, id), "already cancelled");
        assertThrows(BookingRuleException.class, () -> dao.moveFor(support, id, day, T9));
    }
}
