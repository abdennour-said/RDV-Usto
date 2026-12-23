package web;

import dao.SupportDao;
import model.Role;
import model.Ticket;
import model.TicketMessage;
import model.TicketStatus;
import model.User;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The support team's phone: the students' help requests (read, reply, internal note, take, change
 * status) and the students' files (search, see, unlock an account blocked by wrong passwords).
 * {@link SupportDao} checks the role again and tells the student when a request is answered or solved.
 * Giving a temporary password stays on the computer (it has to be read to the student safely).
 */
final class SupportApi {
    private SupportApi() {}

    static Object handle(WebRequest r) throws Exception {
        if (!r.path.startsWith("/support/")) return WebServer.NOT_MINE;
        User me = r.user(Role.SUPPORT);
        SupportDao support = new SupportDao();
        return switch (r.method + " " + r.path) {
            case "GET /support/tickets" -> tickets(r, support);
            case "GET /support/ticket" -> ticket(me, support, r.integer("id"));
            case "POST /support/reply" -> {
                Ticket t = find(me, support, r.integer("id"));
                support.reply(t.id(), me, r.text("body", 2000), r.flag("internal"));
                yield null;
            }
            case "POST /support/take" -> {
                support.take(find(me, support, r.integer("id")).id(), me);
                yield null;
            }
            case "POST /support/status" -> {
                support.setStatus(find(me, support, r.integer("id")).id(), r.choice("status", TicketStatus.class), me);
                yield null;
            }
            case "GET /support/students" -> Views.map("items", support.searchStudents(r.opt("q")).stream().limit(40)
                    .map(SupportApi::student).toList());
            case "GET /support/student" -> {
                SupportDao.StudentFile f = support.student(r.integer("id"));
                if (f == null) throw WebError.notFound();
                Map<String, Object> v = student(f);
                v.put("tickets", support.forStudent(f.id()).stream().map(Views::ticket).toList());
                yield v;
            }
            case "POST /support/unlock" -> {
                if (!support.unlockStudent(r.integer("id"), me)) throw WebError.notFound();
                yield null;
            }
            default -> throw WebError.notFound();
        };
    }

    private static Ticket find(User me, SupportDao support, int id) throws Exception {
        Ticket t = support.find(id, me);
        if (t == null) throw WebError.notFound();
        return t;
    }

    /** Open ones first; "OPEN" = every status but solved. */
    private static Object tickets(WebRequest r, SupportDao support) throws Exception {
        String want = r.opt("status");
        List<Map<String, Object>> items = support.all().stream()
                .filter(t -> want == null || (want.equals("OPEN") ? t.status().open() : t.status().name().equals(want)))
                .limit(80).map(Views::ticket).toList();
        return Views.map("items", items, "waiting", support.waitingForSupport());
    }

    private static Object ticket(User me, SupportDao support, int id) throws Exception {
        Ticket t = find(me, support, id);
        List<Map<String, Object>> messages = new ArrayList<>();
        for (TicketMessage m : support.messages(t.id(), me)) {
            messages.add(Views.map("author", m.authorName(), "support", m.fromSupport(), "internal", m.internal(),
                    "body", m.body(), "when", Views.when(m.createdAt())));
        }
        return Views.map("ticket", Views.ticket(t), "messages", messages, "transcript", t.transcript());
    }

    private static Map<String, Object> student(SupportDao.StudentFile f) {
        return Views.map("id", f.id(), "name", f.fullName(), "email", f.email(), "number", f.studentNumber(),
                "faculty", ui.common.I18n.data(f.faculty()), "level", f.studyLevel(), "phone", f.phone(),
                "active", f.active(), "locked", f.locked(), "mustChange", f.mustChangePassword());
    }
}
