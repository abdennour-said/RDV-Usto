package dao;

import model.Role;
import model.Ticket;
import model.TicketCategory;
import model.TicketStatus;
import model.User;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import testsupport.TestDatabase;

import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Help requests: the life of a request, who may read it, and what support may do to accounts. */
class SupportDaoTest {
    private static User support, other;
    private final SupportDao dao = new SupportDao();

    @BeforeAll
    static void setUp() throws SQLException {
        TestDatabase.prepare();
        int id = TestDatabase.exec("INSERT INTO users (full_name, email, password_hash, role) VALUES ('Meriem Test', ?, '!test', 'SUPPORT')",
                "support." + System.nanoTime() + "@test.local");
        support = new User(id, "Meriem Test", "support@test.local", Role.SUPPORT, null);
        int o = TestDatabase.student("Autre Etudiant");
        other = new User(o, "Autre Etudiant", "x@test.local", Role.STUDENT, null);
    }

    private static User student(String name) throws SQLException {
        return new User(TestDatabase.student(name), name, "s@test.local", Role.STUDENT, null);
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

    @Test
    void aRequestGoesNewThenWaitingThenBackToSupportThenSolved() throws SQLException {
        User s = student("Lina Test");
        int id = dao.create(s.id(), "Je ne peux pas me connecter", TicketCategory.ACCOUNT, "Mon compte est bloqué.", null);
        assertEquals(TicketStatus.NEW, dao.find(id, support).status());
        assertTrue(count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND kind = 'SUPPORT'", support.id()) >= 1,
                "every support member is told about a new request");

        dao.reply(id, support, "Je regarde votre compte.");
        Ticket t = dao.find(id, support);
        assertEquals(TicketStatus.WAITING, t.status(), "after support answers, it waits for the student");
        assertEquals(support.id(), t.assignedTo(), "the member who answers takes the request");
        assertEquals(1, count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND kind = 'SUPPORT'", s.id()));

        dao.reply(id, s, "Merci, toujours bloqué.");
        assertEquals(TicketStatus.IN_PROGRESS, dao.find(id, support).status(), "the student's answer sends it back to support");

        dao.setStatus(id, TicketStatus.RESOLVED, support);
        assertEquals(TicketStatus.RESOLVED, dao.find(id, support).status());
        assertEquals(2, count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND kind = 'SUPPORT'", s.id()),
                "the student is told it is solved");
        assertEquals(3, dao.messages(id, s).size());
    }

    @Test
    void aStudentOnlySeesTheirOwnRequests() throws SQLException {
        User s = student("Sara Test");
        int id = dao.create(s.id(), "Justificatif", TicketCategory.RECEIPT, "Je n'ai pas reçu le PDF.", "Sara : aide\n\nAssistant : …");
        assertNotNull(dao.find(id, s));
        assertNull(dao.find(id, other), "another student cannot open it");
        assertTrue(dao.messages(id, other).isEmpty());
        assertThrows(SQLException.class, () -> dao.reply(id, other, "intrus"));
        assertTrue(dao.find(id, support).fromAssistant(), "a transcript marks a request sent from the assistant");
    }

    @Test
    void onlyAStudentCanOpenARequestAndOnlySupportCanMoveIt() throws SQLException {
        assertThrows(SQLException.class, () -> dao.create(support.id(), "Test", TicketCategory.OTHER, "x", null));
        User s = student("Ines Test");
        int id = dao.create(s.id(), "Question", TicketCategory.OTHER, "Bonjour", null);
        assertThrows(SQLException.class, () -> dao.setStatus(id, TicketStatus.RESOLVED, s));
        assertThrows(SQLException.class, () -> dao.take(id, s));
    }

    @Test
    void accountActionsOnlyTouchStudents() throws SQLException {
        int admin = TestDatabase.exec("INSERT INTO users (full_name, email, password_hash, role) VALUES ('Admin Test', ?, '!test', 'ADMIN')",
                "admin." + System.nanoTime() + "@test.local");
        assertNull(dao.resetStudentPassword(admin, support), "support never resets an administrator's password");
        assertFalse(dao.unlockStudent(admin, support));
        User s = student("Amine Test");
        assertNotNull(dao.resetStudentPassword(s.id(), support));
        User notSupport = new User(other.id(), other.fullName(), other.email(), Role.STUDENT, null);
        assertThrows(SQLException.class, () -> dao.resetStudentPassword(s.id(), notSupport));
    }

    @Test
    void searchFindsAStudentByNameButNotStaff() throws SQLException {
        User s = student("Yasmine Rechercheable");
        List<SupportDao.StudentFile> found = dao.searchStudents("Rechercheable");
        assertTrue(found.stream().anyMatch(f -> f.id() == s.id()));
        assertTrue(dao.searchStudents("Meriem Test").isEmpty(), "only students are listed");
        assertTrue(dao.searchStudents("a").isEmpty(), "at least 2 characters");
    }

    @Test
    void categoryIsGuessedFromTheConversation() {
        assertEquals(TicketCategory.ACCOUNT, TicketCategory.guess("J'ai oublié mon mot de passe"));
        assertEquals(TicketCategory.RECEIPT, TicketCategory.guess("my receipt PDF is wrong"));
        assertEquals(TicketCategory.BOOKING, TicketCategory.guess("je veux annuler mon rendez-vous"));
        assertEquals(TicketCategory.OTHER, TicketCategory.guess("bonjour"));
    }

    // ---------- part 2: internal notes, consent, transfer, activity ----------
    @Test
    void internalNotesAreHiddenFromTheStudentAndChangeNothing() throws SQLException {
        User s = student("Nour Test");
        int id = dao.create(s.id(), "Note", TicketCategory.OTHER, "Bonjour", null);
        int before = count("SELECT COUNT(*) FROM notifications WHERE user_id = ?", s.id());
        dao.reply(id, support, "Vérifier ses absences avant de répondre.", true);
        assertEquals(TicketStatus.NEW, dao.find(id, support).status(), "a note does not change the status");
        assertEquals(before, count("SELECT COUNT(*) FROM notifications WHERE user_id = ?", s.id()), "the student is not told");
        assertEquals(2, dao.messages(id, support).size(), "support sees the note");
        assertEquals(1, dao.messages(id, s).size(), "the student never receives it");
        assertEquals(1, dao.find(id, s).messages(), "the count shown does not include notes");
        assertThrows(SQLException.class, () -> dao.reply(id, s, "moi aussi", true), "a student cannot write a note");
    }

    @Test
    void theAccountIsViewedOnlyWithConsentOnAnOpenRequest() throws SQLException {
        User s = student("Yasmine Test");
        int id = dao.create(s.id(), "Rendez-vous", TicketCategory.BOOKING, "Je ne vois pas mon rendez-vous.", null);
        assertThrows(SQLException.class, () -> dao.openAccountView(s.id(), support), "no consent: refused");
        assertThrows(SQLException.class, () -> dao.setConsent(id, other, true), "only the owner gives consent");
        dao.setConsent(id, s, true);
        assertEquals(id, dao.openAccountView(s.id(), support).id());
        assertEquals(1, count("SELECT COUNT(*) FROM account_events WHERE user_id = ? AND kind = 'ACCOUNT_VIEWED' AND actor_id = ?",
                s.id(), support.id()), "the visit is in the account's activity");
        assertTrue(count("SELECT COUNT(*) FROM notifications WHERE user_id = ? AND message LIKE '%a consulté votre compte%'", s.id()) == 1,
                "the student is told");
        assertThrows(SQLException.class, () -> dao.openAccountView(s.id(), other), "only support members");
        dao.setStatus(id, TicketStatus.RESOLVED, support);
        assertThrows(SQLException.class, () -> dao.openAccountView(s.id(), support), "a solved request no longer allows it");
    }

    @Test
    void aTransferCreatesAServiceRequestAndClosesTheHelpRequest() throws SQLException {
        User s = student("Amine Test");
        int service = TestDatabase.service("Scolarité test " + System.nanoTime());
        int id = dao.create(s.id(), "Relevé de notes faux", TicketCategory.OTHER, "Ma note de maths manque.", null);
        int request = dao.transfer(id, support, service, "Scolarité", "Note de maths manquante sur le relevé.");
        assertTrue(request > 0);
        assertEquals(1, count("SELECT COUNT(*) FROM requests WHERE id = ? AND student_id = ? AND service_id = ? AND status = 'NEW'",
                request, s.id(), service), "the service receives a request in the student's name");
        Ticket t = dao.find(id, support);
        assertEquals(TicketStatus.RESOLVED, t.status());
        assertEquals(request, t.transferredRequestId());
        assertNotNull(t.transferredService());
        assertEquals(2, dao.messages(id, s).size(), "the student reads where it went");
        assertThrows(SQLException.class, () -> dao.transfer(id, support, service, "Scolarité", "encore"), "only once");
    }

    @Test
    void theActivityShowsSignInsLocksAndSupportActions() throws SQLException {
        User s = student("Rania Test");
        AccountEventDao events = new AccountEventDao();
        events.record(s.id(), AccountEventDao.LOGIN_FAILED, null, null);
        events.record(s.id(), AccountEventDao.LOCKED, null, null);
        dao.unlockStudent(s.id(), support);
        dao.create(s.id(), "Bloqué", TicketCategory.ACCOUNT, "Je suis bloquée.", null);
        List<SupportDao.Activity> list = dao.activity(s.id(), 50);
        assertTrue(list.stream().anyMatch(a -> a.text().equals("Mot de passe erroné") && a.warning()));
        assertTrue(list.stream().anyMatch(a -> a.text().startsWith("Compte bloqué") && a.warning()));
        assertTrue(list.stream().anyMatch(a -> a.text().equals("Compte débloqué") && "Meriem Test".equals(a.actor())),
                "an unlock by support says who did it");
        assertTrue(list.stream().anyMatch(a -> a.kind() == SupportDao.ActivityKind.SUPPORT));
        for (int i = 1; i < list.size(); i++) assertFalse(list.get(i).when().isAfter(list.get(i - 1).when()), "newest first");
    }
}
