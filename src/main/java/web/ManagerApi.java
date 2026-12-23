package web;

import dao.AppointmentDao;
import dao.DepartmentDao;
import dao.RequestDao;
import dao.ServiceDao;
import model.Appointment;
import model.AppointmentStatus;
import model.Request;
import model.RequestStatus;
import model.Role;
import model.Service;
import model.User;
import ui.common.I18n;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * A service manager's phone (and a department manager's, on the service they choose): the day's
 * appointments, confirming / declining / completing / marking absent, and answering students' written
 * requests. The DAOs tell the student (notifications) and offer a freed place to the waiting list.
 */
final class ManagerApi {
    private static final AppointmentDao appointments = new AppointmentDao();
    private static final RequestDao requests = new RequestDao();

    private ManagerApi() {}

    static Object handle(WebRequest r) throws Exception {
        if (!r.path.startsWith("/manager/")) return WebServer.NOT_MINE;
        User me = r.user(Role.MANAGER, Role.DEPT_MANAGER);
        return switch (r.method + " " + r.path) {
            case "GET /manager/services" -> services(r, me);
            case "POST /manager/service" -> choose(r, me);
            case "GET /manager/agenda" -> agenda(r, me);
            case "POST /manager/status" -> setStatus(r, me);
            case "GET /manager/requests" -> listRequests(r, me);
            case "POST /manager/respond" -> respond(r, me);
            default -> throw WebError.notFound();
        };
    }

    // ---------- which service ----------
    /** A manager: their own service. A department manager: the active services of their department. */
    private static List<Service> myServices(User me) throws Exception {
        if (me.role() == Role.MANAGER) {
            Service s = me.serviceId() == null ? null : new ServiceDao().findById(me.serviceId());
            return s == null ? List.of() : List.of(s);
        }
        DepartmentDao departments = new DepartmentDao();
        Integer dept = departments.departmentOfUser(me.id());
        return dept == null ? List.of() : departments.services(dept).stream().filter(Service::active).toList();
    }

    /** The service this phone works on (a department manager's choice, else the first). */
    static Service current(WebRequest r, User me) throws Exception {
        List<Service> mine = myServices(me);
        if (mine.isEmpty()) throw WebError.bad(I18n.t("Aucun service n'est lié à ce compte."));
        Integer chosen = r.session.chosenService;
        return mine.stream().filter(s -> chosen != null && s.id() == chosen).findFirst().orElse(mine.get(0));
    }

    private static Object services(WebRequest r, User me) throws Exception {
        List<Service> mine = myServices(me);
        Service cur = mine.isEmpty() ? null : current(r, me);
        return Views.map("items", mine.stream().map(Views::service).toList(), "current", cur == null ? null : cur.id(),
                "canChoose", me.role() == Role.DEPT_MANAGER && mine.size() > 1);
    }

    private static Object choose(WebRequest r, User me) throws Exception {
        int id = r.integer("id");
        if (myServices(me).stream().noneMatch(s -> s.id() == id)) throw WebError.forbidden();
        r.session.chosenService = id;
        return null;
    }

    // ---------- appointments ----------
    private static Object agenda(WebRequest r, User me) throws Exception {
        Service s = current(r, me);
        LocalDate day = r.optDate("date") == null ? LocalDate.now() : r.date("date");
        List<Appointment> all = appointments.findByService(s.id());
        List<Map<String, Object>> items = all.stream().filter(a -> a.date().equals(day))
                .sorted(Comparator.comparing(Appointment::startTime)).map(ManagerApi::withActions).toList();
        List<Map<String, Object>> waiting = all.stream()
                .filter(a -> a.status() == AppointmentStatus.PENDING && Views.upcoming(a))
                .sorted(Comparator.comparing(Appointment::date).thenComparing(Appointment::startTime))
                .limit(20).map(ManagerApi::withActions).toList();
        long newRequests = requests.findByService(s.id()).stream().filter(x -> x.status() == RequestStatus.NEW).count();
        return Views.map("service", Views.service(s), "date", day.toString(), "day", Views.day(day), "items", items,
                "pending", waiting, "newRequests", newRequests);
    }

    /** The appointment with the changes its current status allows. */
    static Map<String, Object> withActions(Appointment a) {
        Map<String, Object> v = Views.appointment(a);
        v.put("actions", List.of(AppointmentStatus.CONFIRMED, AppointmentStatus.CANCELLED, AppointmentStatus.DONE,
                AppointmentStatus.ABSENT).stream().filter(t -> allowed(a.status(), t)).map(Enum::name).toList());
        return v;
    }

    /** The same moves as the desktop screens and the assistant. */
    static boolean allowed(AppointmentStatus from, AppointmentStatus to) {
        return switch (to) {
            case CONFIRMED -> from == AppointmentStatus.PENDING;
            case CANCELLED -> from == AppointmentStatus.PENDING || from == AppointmentStatus.CONFIRMED;
            case DONE, ABSENT -> from == AppointmentStatus.CONFIRMED || from == AppointmentStatus.IN_PROGRESS
                                 || from == AppointmentStatus.PENDING;
            default -> false;
        };
    }

    private static Object setStatus(WebRequest r, User me) throws Exception {
        Service s = current(r, me);
        int id = r.integer("id");
        AppointmentStatus target = r.choice("status", AppointmentStatus.class);
        Appointment a = appointments.findById(id);
        if (a == null || a.serviceId() != s.id()) throw WebError.notFound();
        if (!allowed(a.status(), target)) throw WebError.bad(I18n.t("Ce changement n'est pas possible pour ce rendez-vous."));
        appointments.updateStatus(a.id(), target);                  // notifies the student
        return Views.map("status", target.name(), "statusLabel", target.label());
    }

    // ---------- written requests ----------
    private static Object listRequests(WebRequest r, User me) throws Exception {
        Service s = current(r, me);
        RequestStatus status = r.optChoice("status", RequestStatus.class);
        List<Map<String, Object>> items = requests.findByService(s.id()).stream()
                .filter(x -> status == null || x.status() == status).limit(60).map(Views::request).toList();
        return Views.map("service", Views.service(s), "items", items);
    }

    private static Object respond(WebRequest r, User me) throws Exception {
        Service s = current(r, me);
        int id = r.integer("id");
        RequestStatus status = r.choice("status", RequestStatus.class);
        if (status == RequestStatus.NEW) throw WebError.bad(I18n.t("Requête invalide."));
        String reply = r.optText("reply", 2000);
        Request q = requests.findByService(s.id()).stream().filter(x -> x.id() == id).findFirst().orElseThrow(WebError::notFound);
        if (requests.respond(q.id(), s.id(), status, reply) == 0) throw WebError.notFound();   // notifies the student
        return null;
    }
}
