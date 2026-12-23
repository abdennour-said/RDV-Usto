package web;

import dao.AppointmentDao;
import dao.AvailabilityDao;
import dao.BookingRules;
import dao.NotificationDao;
import dao.RequestDao;
import dao.ServiceDao;
import dao.ServiceSettingsDao;
import dao.SupportDao;
import model.Appointment;
import model.AppointmentStatus;
import model.Role;
import model.Service;
import model.ServiceRules;
import model.Ticket;
import model.TicketCategory;
import model.TicketMessage;
import model.User;
import ui.common.I18n;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The student's phone: home, booking (service, day, time, reason), their appointments, their written
 * requests to services, and their help requests to the support team. The same rules as the desktop:
 * the service's rules are checked by {@link BookingRules} and by the DAOs, which also send the
 * notifications.
 */
final class StudentApi {
    private static final AppointmentDao appointments = new AppointmentDao();
    private static final AvailabilityDao availability = new AvailabilityDao();
    private static final ServiceDao services = new ServiceDao();
    private static final RequestDao requests = new RequestDao();
    private static final ServiceSettingsDao settings = new ServiceSettingsDao();

    private StudentApi() {}

    static Object handle(WebRequest r) throws Exception {
        if (!r.path.startsWith("/student/")) return WebServer.NOT_MINE;
        User me = r.user(Role.STUDENT);
        return switch (r.method + " " + r.path) {
            case "GET /student/home" -> home(me);
            case "GET /student/services" -> services(me);
            case "GET /student/dates" -> dates(me, r);
            case "GET /student/times" -> times(me, r);
            case "POST /student/book" -> book(me, r);
            case "GET /student/appointments" -> myAppointments(me);
            case "POST /student/cancel" -> cancel(me, r);
            case "GET /student/requests" -> Views.map("items", requests.findByStudent(me.id()).stream().map(Views::request).toList());
            case "POST /student/request" -> sendRequest(me, r);
            case "GET /student/tickets" -> Views.map("items", new SupportDao().forStudent(me.id()).stream().map(Views::ticket).toList());
            case "GET /student/ticket" -> ticket(me, r.integer("id"));
            case "POST /student/ticket" -> newTicket(me, r);
            case "POST /student/ticket/reply" -> replyTicket(me, r);
            default -> throw WebError.notFound();
        };
    }

    // ---------- home ----------
    private static Object home(User me) throws Exception {
        List<Appointment> mine = appointments.findByStudent(me.id());
        List<Map<String, Object>> next = mine.stream().filter(Views::upcoming)
                .sorted(Comparator.comparing(Appointment::date).thenComparing(Appointment::startTime))
                .limit(3).map(Views::appointment).toList();
        long pending = mine.stream().filter(a -> a.status() == AppointmentStatus.PENDING && Views.upcoming(a)).count();
        long openRequests = requests.findByStudent(me.id()).stream()
                .filter(x -> x.status() == model.RequestStatus.NEW || x.status() == model.RequestStatus.IN_REVIEW).count();
        return Views.map("next", next, "upcoming", mine.stream().filter(Views::upcoming).count(), "pending", pending,
                "openRequests", openRequests, "unread", new NotificationDao().unreadCount(me.id()));
    }

    // ---------- booking ----------
    /** The services this student may book (a department's services are only for its students). */
    private static List<Service> allowed(User me) throws Exception {
        return services.findForStudent(me.id()).stream().filter(Service::active).toList();
    }

    private static Service allowedService(User me, int id) throws Exception {
        return allowed(me).stream().filter(s -> s.id() == id).findFirst().orElseThrow(WebError::notFound);
    }

    private static Object services(User me) throws Exception {
        return Views.map("items", allowed(me).stream().map(Views::service).toList());
    }

    /** The next days with free times (at most 30), each with its short labels for the day picker. */
    private static Object dates(User me, WebRequest r) throws Exception {
        Service s = allowedService(me, r.integer("service"));
        List<Map<String, Object>> out = new ArrayList<>();
        for (LocalDate d : availability.findOpenDates(s.id(), LocalDate.now())) {
            if (out.size() >= 30) break;
            if (BookingRules.dayProblem(s.id(), d) != null) continue;
            if (freeTimes(s, d).isEmpty()) continue;
            out.add(Views.map("date", d.toString(), "day", Views.day(d),
                    "weekday", d.format(java.time.format.DateTimeFormatter.ofPattern("EEE", I18n.locale())), "number", d.getDayOfMonth(), "month", d.format(java.time.format.DateTimeFormatter.ofPattern("MMM", I18n.locale()))));
        }
        return Views.map("service", Views.service(s), "items", out);
    }

    /** Free times of that day, without those already past or too soon for the service's notice. */
    private static List<LocalTime> freeTimes(Service s, LocalDate d) throws Exception {
        LocalDateTime earliest = BookingRules.earliest(s.id());
        return availability.findFreeTimes(s.id(), d, s.durationMin()).stream()
                .filter(t -> !LocalDateTime.of(d, t).isBefore(earliest)).toList();
    }

    private static Object times(User me, WebRequest r) throws Exception {
        Service s = allowedService(me, r.integer("service"));
        LocalDate d = r.date("date");
        String problem = d.isBefore(LocalDate.now()) ? I18n.t("Cette date est passée.") : BookingRules.dayProblem(s.id(), d);
        List<String> times = problem != null ? List.of() : freeTimes(s, d).stream().map(t -> t.format(Views.HM)).toList();
        ServiceRules rules = settings.rules(s.id());
        return Views.map("day", Views.day(d), "problem", problem, "items", times,
                "instructions", rules.hasInstructions() ? rules.instructions().strip() : null);
    }

    private static Object book(User me, WebRequest r) throws Exception {
        Service s = allowedService(me, r.integer("service"));
        LocalDate d = r.date("date");
        LocalTime t = r.time("time");
        String reason = r.text("reason", 200);
        if (!freeTimes(s, d).contains(t)) throw WebError.bad(I18n.t("Ce créneau n'est plus libre. Choisissez-en un autre."));
        String ref = appointments.create(me.id(), s.id(), d, t, s.durationMin(), reason, null);   // rules checked inside
        ServiceRules rules = settings.rules(s.id());
        Integer id = appointments.findByStudent(me.id()).stream().filter(a -> ref.equals(a.reference()))
                .map(model.Appointment::id).findFirst().orElse(null);
        return Views.map("id", id, "ref", ref, "confirmed", rules.autoConfirm(), "service", I18n.data(s.name()), "day", Views.day(d),
                "time", t.format(Views.HM), "location", I18n.data(s.location()),
                "instructions", rules.hasInstructions() ? rules.instructions().strip() : null);
    }

    // ---------- my appointments ----------
    private static Object myAppointments(User me) throws Exception {
        List<Map<String, Object>> items = new ArrayList<>();
        List<Appointment> list = new ArrayList<>(appointments.findByStudent(me.id()));
        // upcoming first (soonest first), then the past (latest first)
        list.sort(Comparator.comparing((Appointment a) -> !Views.upcoming(a))
                .thenComparing((x, y) -> Views.upcoming(x) ? compare(x, y) : compare(y, x)));
        for (Appointment a : list) {
            Map<String, Object> v = Views.appointment(a);
            v.put("canCancel", canCancel(a));
            items.add(v);
        }
        return Views.map("items", items);
    }

    private static int compare(Appointment x, Appointment y) {
        int c = x.date().compareTo(y.date());
        return c != 0 ? c : x.startTime().compareTo(y.startTime());
    }

    static boolean canCancel(Appointment a) {
        if (!Views.upcoming(a) || a.status() == AppointmentStatus.IN_PROGRESS) return false;
        try {
            BookingRules.checkCancel(a);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static Object cancel(User me, WebRequest r) throws Exception {
        int id = r.integer("id");
        Appointment a = appointments.findByStudent(me.id()).stream().filter(x -> x.id() == id).findFirst()
                .orElseThrow(WebError::notFound);
        if (!Views.upcoming(a) || a.status() == AppointmentStatus.IN_PROGRESS) {
            throw WebError.bad(I18n.t("Ce rendez-vous ne peut plus être annulé."));
        }
        BookingRules.checkCancel(a);                                     // the service's cancellation deadline
        if (appointments.cancelByStudent(a.id(), me.id()) == 0) throw WebError.bad(I18n.t("Ce rendez-vous ne peut plus être annulé."));
        return null;
    }

    // ---------- written requests to a service ----------
    private static Object sendRequest(User me, WebRequest r) throws Exception {
        Service s = allowedService(me, r.integer("service"));
        String subject = r.text("subject", 120);
        String message = r.text("message", 2000);
        requests.create(me.id(), s.id(), subject, message);              // the service is notified inside
        return null;
    }

    // ---------- help requests to the support team ----------
    private static Object ticket(User me, int id) throws Exception {
        SupportDao support = new SupportDao();
        Ticket t = support.find(id, me);
        if (t == null || t.studentId() != me.id()) throw WebError.notFound();
        List<Map<String, Object>> messages = new ArrayList<>();
        for (TicketMessage m : support.messages(t.id(), me)) {
            if (m.internal()) continue;                                  // never the support team's notes
            messages.add(Views.map("author", m.authorName(), "support", m.fromSupport(), "body", m.body(),
                    "when", Views.when(m.createdAt())));
        }
        return Views.map("ticket", Views.ticket(t), "messages", messages);
    }

    private static Object newTicket(User me, WebRequest r) throws Exception {
        String subject = r.text("subject", 120);
        String message = r.text("message", 2000);
        TicketCategory category = r.optChoice("category", TicketCategory.class);
        int id = new SupportDao().create(me.id(), subject, category == null ? TicketCategory.OTHER : category, message, null);
        return Views.map("id", id);
    }

    private static Object replyTicket(User me, WebRequest r) throws Exception {
        SupportDao support = new SupportDao();
        Ticket t = support.find(r.integer("id"), me);
        if (t == null || t.studentId() != me.id()) throw WebError.notFound();
        support.reply(t.id(), me, r.text("body", 2000));
        return null;
    }
}
