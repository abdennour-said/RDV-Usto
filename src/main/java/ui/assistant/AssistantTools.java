package ui.assistant;

import com.anthropic.core.JsonValue;
import com.anthropic.models.messages.Tool;
import dao.AdminDao;
import dao.AnnouncementDao;
import dao.AppointmentDao;
import dao.AvailabilityDao;
import dao.FaqDao;
import dao.RequestDao;
import dao.ServiceDao;
import model.Announcement;
import model.Appointment;
import model.AppointmentStatus;
import model.Faq;
import model.Request;
import model.RequestStatus;
import model.Role;
import model.Service;
import model.User;
import ui.common.I18n;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Callable;

/**
 * What the assistant can do, per role, and how each action runs.
 *
 * Reading tools run at once. Every tool that changes something (book, cancel, answer, announce...)
 * returns a {@link Confirmation}: the chat shows it as a card and nothing happens until the user
 * clicks "Confirmer". The card's text is built here from the real data, never from the model's words.
 *
 * Ownership is enforced here, not trusted to the model: a student only touches their own appointments,
 * a manager only their own service (the DAOs also check {@code service_id}).
 */
public final class AssistantTools {
    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private final User user;
    private final AppointmentDao appointments = new AppointmentDao();
    private final AvailabilityDao availability = new AvailabilityDao();
    private final RequestDao requests = new RequestDao();
    private final ServiceDao services = new ServiceDao();
    private final FaqDao faqs = new FaqDao();
    private final AnnouncementDao announcements = new AnnouncementDao();
    private final AdminDao admin = new AdminDao();

    public AssistantTools(User user) {
        this.user = user;
    }

    // =====================================================================
    // Results of a tool call
    // =====================================================================
    public sealed interface Outcome permits Done, Confirmation {}

    /** A finished call: the text sent back to the model. */
    public record Done(String result, boolean error) implements Outcome {}

    /** A change waiting for the user's yes: a title, the details shown on the card, and what to run. */
    public record Confirmation(String title, List<String[]> details, Callable<String> action) implements Outcome {}

    private static Done ok(String text) { return new Done(text, false); }
    private static Done fail(String text) { return new Done(text, true); }

    // =====================================================================
    // Tool definitions (what the model is told it can call)
    // =====================================================================
    public List<Tool> definitions() {
        List<Tool> tools = new ArrayList<>();
        tools.add(tool("list_services", "List the university services (id, name, description, appointment length, location).",
                Map.of(), List.of()));
        switch (user.role()) {
            case STUDENT -> {
                tools.add(tool("find_free_times",
                        "Free appointment times of a service. Without a date: the next open dates and the free times of the first one. "
                        + "Always call this before proposing or booking a time.",
                        props("service_id", integer("Service id from list_services"),
                              "date", string("Optional day, format YYYY-MM-DD")),
                        List.of("service_id")));
                tools.add(tool("book_appointment",
                        "Book an appointment for the student. The app asks the student to confirm before anything is saved.",
                        props("service_id", integer("Service id"),
                              "date", string("Day, format YYYY-MM-DD"),
                              "time", string("Start time, format HH:mm, one of the free times"),
                              "reason", string("Short reason for the appointment, in the student's words")),
                        List.of("service_id", "date", "time", "reason")));
                tools.add(tool("my_appointments", "The student's appointments (reference, service, date, time, status).", Map.of(), List.of()));
                tools.add(tool("cancel_appointment",
                        "Cancel one of the student's appointments (only pending or confirmed ones). The app asks to confirm first.",
                        props("reference", string("Appointment reference, e.g. RDV-0013")), List.of("reference")));
                tools.add(tool("my_requests", "The student's written requests to services, with status and reply.", Map.of(), List.of()));
                tools.add(tool("search_faq", "Search the services' published frequently asked questions and answers.",
                        props("query", string("A few keywords")), List.of("query")));
                tools.add(tool("send_request",
                        "Send a written request (question, document request, complaint) to a service. The app asks to confirm first.",
                        props("service_id", integer("Service id"),
                              "subject", string("Short subject, max 120 characters"),
                              "message", string("The message for the service")),
                        List.of("service_id", "subject", "message")));
                tools.add(tool("contact_support",
                        "Pass the student's problem to a person of the support team (help desk) when you cannot solve it: account "
                        + "or password trouble, a receipt problem, an error in the app, or anything your tools cannot do. This "
                        + "conversation is attached automatically. The app asks the student to confirm first.",
                        props("subject", string("Short subject, max 120 characters, in the student's language"),
                              "category", string("ACCOUNT, BOOKING, RECEIPT or OTHER"),
                              "message", string("A short summary of the problem for the support team")),
                        List.of("subject", "category", "message")));
            }
            case MANAGER, DEPT_MANAGER -> {               // a department manager works on the service chosen in their app
                tools.add(tool("list_appointments",
                        "Appointments of the manager's service, soonest first. Optional filters.",
                        props("date", string("Optional day, format YYYY-MM-DD"),
                              "status", string("Optional: PENDING, CONFIRMED, IN_PROGRESS, DONE, ABSENT or CANCELLED")),
                        List.of()));
                tools.add(tool("set_appointment_status",
                        "Confirm, decline (cancel), complete or mark absent an appointment of the service. The app asks to confirm first.",
                        props("reference", string("Appointment reference, e.g. RDV-0013"),
                              "status", string("CONFIRMED, CANCELLED, DONE or ABSENT")),
                        List.of("reference", "status")));
                tools.add(tool("list_requests",
                        "Written requests sent by students to the service, newest first.",
                        props("status", string("Optional: NEW, IN_REVIEW, ACCEPTED or REJECTED")), List.of()));
                tools.add(tool("answer_request",
                        "Answer a student's request: accept, decline, or put under review, with a reply. The app asks to confirm first.",
                        props("request_id", integer("Request id from list_requests"),
                              "decision", string("ACCEPTED, REJECTED or IN_REVIEW"),
                              "reply", string("The reply sent to the student")),
                        List.of("request_id", "decision", "reply")));
                tools.add(announcementTool("audience: SERVICE (students of this service) or ALL (every student)"));
            }
            case SUPPORT -> {                            // read only: the support team acts in its own screens
                tools.add(tool("list_tickets",
                        "Students' help requests to the support team (reference, student, subject, category, status, who handles it, "
                        + "last update), open ones first. Optional status filter.",
                        props("status", string("Optional: NEW, IN_PROGRESS, WAITING (waiting for the student), RESOLVED or OPEN (all but resolved)")),
                        List.of()));
                tools.add(tool("read_ticket",
                        "One help request with its messages (student, support replies and internal notes) and the attached "
                        + "assistant conversation, if any.",
                        props("reference", string("Request reference from list_tickets, e.g. #0012 or 12")), List.of("reference")));
            }
            case ADMIN -> {
                tools.add(tool("platform_stats", "University-wide figures: appointments by status and today's load per service.", Map.of(), List.of()));
                tools.add(tool("list_appointments",
                        "Appointments of every service, soonest first. Optional filters.",
                        props("date", string("Optional day, format YYYY-MM-DD"),
                              "status", string("Optional: PENDING, CONFIRMED, IN_PROGRESS, DONE, ABSENT or CANCELLED"),
                              "service_id", integer("Optional service id")),
                        List.of()));
                tools.add(announcementTool("audience: ALL (every student) or SERVICE (students of service_id)"));
            }
        }
        return tools;
    }

    private Tool announcementTool(String audienceHelp) {
        Map<String, Object> p = props("title", string("Title, max 120 characters"),
                "body", string("The announcement text, max 1000 characters"),
                "audience", string(audienceHelp),
                "important", Map.of("type", "boolean", "description", "Highlight in red for students"));
        if (user.role() == Role.ADMIN) {
            p = new LinkedHashMap<>(p);
            p.put("service_id", integer("Required when audience is SERVICE"));
        }
        return tool("post_announcement",
                "Send an announcement to students; they receive it as a notification. The app asks to confirm first.",
                p, List.of("title", "body", "audience", "important"));
    }

    private static Tool tool(String name, String description, Map<String, Object> properties, List<String> required) {
        Tool.InputSchema.Properties.Builder pb = Tool.InputSchema.Properties.builder();
        properties.forEach((k, v) -> pb.putAdditionalProperty(k, JsonValue.from(v)));
        return Tool.builder()
                .name(name)
                .description(description)
                .inputSchema(Tool.InputSchema.builder().properties(pb.build()).required(required).build())
                .build();
    }

    private static Map<String, Object> props(Object... keyValues) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) m.put((String) keyValues[i], keyValues[i + 1]);
        return m;
    }

    private static Map<String, Object> string(String d) { return Map.of("type", "string", "description", d); }
    private static Map<String, Object> integer(String d) { return Map.of("type", "integer", "description", d); }

    // =====================================================================
    // Running a call
    // =====================================================================
    /** Runs a reading tool, or prepares the confirmation of a change. Never throws: errors go back to the model. */
    public Outcome handle(String name, Map<String, Object> in) {
        try {
            return switch (name) {
                case "list_services" -> listServices();
                case "find_free_times" -> student(() -> findFreeTimes(in));
                case "book_appointment" -> student(() -> book(in));
                case "my_appointments" -> student(this::myAppointments);
                case "cancel_appointment" -> student(() -> cancel(in));
                case "my_requests" -> student(this::myRequests);
                case "search_faq" -> student(() -> searchFaq(in));
                case "send_request" -> student(() -> sendRequest(in));
                case "contact_support" -> student(() -> contactSupport(in));
                case "list_appointments" -> listAppointments(in);
                case "set_appointment_status" -> manager(() -> setStatus(in));
                case "list_requests" -> manager(() -> listRequests(in));
                case "answer_request" -> manager(() -> answerRequest(in));
                case "post_announcement" -> postAnnouncement(in);
                case "platform_stats" -> adminOnly(this::stats);
                case "list_tickets" -> support(() -> listTickets(in));
                case "read_ticket" -> support(() -> readTicket(in));
                default -> fail("Unknown tool: " + name);
            };
        } catch (IllegalArgumentException ex) {
            return fail(ex.getMessage());
        } catch (Exception ex) {
            ex.printStackTrace();
            return fail("Database error: " + ex.getMessage());
        }
    }

    private interface Step { Outcome run() throws Exception; }

    private Outcome student(Step s) throws Exception {
        return user.role() == Role.STUDENT ? s.run() : fail("Only for students.");
    }

    private Outcome manager(Step s) throws Exception {
        if (!managesService() || user.serviceId() == null) return fail("Only for a service manager.");
        return s.run();
    }

    /** A service manager, or a department manager working on one of their department's services. */
    private boolean managesService() { return user.role() == Role.MANAGER || user.role() == Role.DEPT_MANAGER; }

    /** A help request to the support team, with this conversation attached ("Parler au support"). */
    private Outcome contactSupport(Map<String, Object> in) {
        String subject = text(in, "subject", 120);
        String message = text(in, "message", 2000);
        model.TicketCategory category;
        try {
            category = model.TicketCategory.valueOf(String.valueOf(in.getOrDefault("category", "OTHER")).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            category = model.TicketCategory.OTHER;
        }
        model.TicketCategory c = category;
        String transcript = Handoff.transcript();
        List<String[]> details = new ArrayList<>();
        details.add(new String[]{I18n.t("Sujet"), subject});
        details.add(new String[]{I18n.t("Catégorie"), c.label()});
        details.add(new String[]{I18n.t("Message"), message});
        details.add(new String[]{I18n.t("Pièce jointe"), I18n.t("Votre conversation avec Maw3idi")});
        return new Confirmation(I18n.t("Transmettre au support ?"), details, () -> {
            int id = new dao.SupportDao().create(user.id(), subject, c, message, transcript);
            return "Help request " + model.Ticket.reference(id) + " sent to the support team. A person will answer in the "
                    + "student's \"Support\" page and in their notifications.";
        });
    }

    private Outcome support(Step s) throws Exception {
        return user.role() == Role.SUPPORT ? s.run() : fail("Only for the support team.");
    }

    private Outcome listTickets(Map<String, Object> in) throws Exception {
        String want = String.valueOf(in.getOrDefault("status", "")).trim().toUpperCase(Locale.ROOT);
        StringBuilder b = new StringBuilder();
        int n = 0;
        for (model.Ticket t : new dao.SupportDao().all()) {
            if (!want.isEmpty() && !(want.equals("OPEN") ? t.status().open() : t.status().name().equals(want))) continue;
            if (++n > 30) { b.append("(more not shown)\n"); break; }
            b.append(t.reference()).append(" | ").append(t.studentName()).append(" | ").append(t.subject())
             .append(" | ").append(t.category()).append(" | ").append(t.status())
             .append(t.lastFromStudent() && t.status().open() ? " (student wrote last: needs an answer)" : "")
             .append(" | handled by ").append(t.assignedName() == null ? "nobody yet" : t.assignedName())
             .append(" | updated ").append(t.updatedAt()).append(t.fromAssistant() ? " | from Maw3idi" : "").append('\n');
        }
        return ok(n == 0 ? "No help request" + (want.isEmpty() ? "." : " with status " + want + ".") : b.toString());
    }

    private Outcome readTicket(Map<String, Object> in) throws Exception {
        String ref = String.valueOf(in.getOrDefault("reference", "")).replaceAll("\\D", "");
        if (ref.isEmpty()) throw new IllegalArgumentException("reference is required");
        dao.SupportDao dao = new dao.SupportDao();
        model.Ticket t = dao.find(Integer.parseInt(ref), user);
        if (t == null) return fail("No help request " + ref + ".");
        StringBuilder b = new StringBuilder(t.reference() + " \"" + t.subject() + "\" from " + t.studentName()
                + ", category " + t.category() + ", status " + t.status() + ", handled by "
                + (t.assignedName() == null ? "nobody yet" : t.assignedName()) + ", created " + t.createdAt() + "\n");
        if (t.transferredService() != null) b.append("Transferred to the service ").append(t.transferredService()).append('\n');
        for (model.TicketMessage m : dao.messages(t.id(), user)) {
            b.append("- ").append(m.createdAt()).append(' ').append(m.authorName())
             .append(m.internal() ? " (internal note)" : m.fromSupport() ? " (support)" : " (student)").append(": ")
             .append(m.body().length() > 600 ? m.body().substring(0, 600) + "…" : m.body()).append('\n');
        }
        if (t.transcript() != null && !t.transcript().isBlank()) {
            String tr = t.transcript();
            b.append("Attached assistant conversation:\n").append(tr.length() > 1500 ? tr.substring(0, 1500) + "…" : tr);
        }
        return ok(b.toString());
    }

    private Outcome adminOnly(Step s) throws Exception {
        return user.role() == Role.ADMIN ? s.run() : fail("Only for administrators.");
    }

    // ---------- shared ----------
    private Outcome listServices() throws Exception {
        StringBuilder b = new StringBuilder();
        List<Service> list = user.role() == Role.STUDENT ? services.findForStudent(user.id()) : services.findAll();
        for (Service s : list) {
            if (!s.active() && user.role() == Role.STUDENT) continue;
            b.append("id=").append(s.id()).append(" | ").append(s.name())
             .append(" | ").append(s.durationMin()).append(" min | ").append(nz(s.location()))
             .append(s.active() ? "" : " | inactive").append(" | ").append(nz(s.description())).append('\n');
        }
        return ok(b.length() == 0 ? "No service." : b.toString());
    }

    // ---------- student ----------
    private Outcome findFreeTimes(Map<String, Object> in) throws Exception {
        Service s = activeService(intArg(in, "service_id"));
        LocalDate date = optDate(in, "date");
        StringBuilder b = new StringBuilder("Service: " + s.name() + " (" + s.durationMin() + " min)\n");
        if (date == null) {
            List<LocalDate> open = availability.findOpenDates(s.id(), LocalDate.now());
            if (open.isEmpty()) return ok(b + "No open date for now.");
            b.append("Open dates: ");
            open.stream().limit(10).forEach(d -> b.append(d).append(" (").append(d.getDayOfWeek()).append(") "));
            date = open.get(0);
            b.append('\n');
        }
        if (date.isBefore(LocalDate.now())) return fail("This date is in the past.");
        String closed = dao.BookingRules.dayProblem(s.id(), date);
        if (closed != null) return ok(b + "Not bookable on " + date + ": " + closed);
        List<LocalTime> free = availability.findFreeTimes(s.id(), date, s.durationMin());
        if (date.equals(LocalDate.now())) free = free.stream().filter(t -> t.isAfter(LocalTime.now())).toList();
        b.append("Free times on ").append(date).append(" (").append(date.getDayOfWeek()).append("): ");
        if (free.isEmpty()) b.append("none");
        free.forEach(t -> b.append(t.format(HM)).append(' '));
        model.ServiceRules rules = new dao.ServiceSettingsDao().rules(s.id());
        if (rules.hasInstructions()) b.append("\nInstructions from the service (tell the student): ").append(rules.instructions().strip());
        return ok(b.toString());
    }

    private Outcome book(Map<String, Object> in) throws Exception {
        Service s = activeService(intArg(in, "service_id"));
        LocalDate date = date(in, "date");
        LocalTime time = time(in, "time");
        String reason = text(in, "reason", 200);
        if (date.isBefore(LocalDate.now()) || (date.equals(LocalDate.now()) && !time.isAfter(LocalTime.now()))) {
            return fail("This time is in the past.");
        }
        try {
            dao.BookingRules.checkBooking(user.id(), s.id(), date, time);   // the service's rules, before the card
        } catch (dao.BookingRuleException rule) {
            return fail("Refused by the service's rules: " + rule.getMessage());
        }
        List<LocalTime> free = availability.findFreeTimes(s.id(), date, s.durationMin());
        if (!free.contains(time)) return fail("This time is not free. Call find_free_times and propose a free one.");
        List<String[]> details = List.of(
                row(I18n.t("Service"), s.name()),
                row(I18n.t("Date"), date.format(I18n.date("EEEE d MMMM yyyy"))),
                row(I18n.t("Horaire"), time.format(HM) + " (" + s.durationMin() + I18n.t(" min") + ")"),
                row(I18n.t("Lieu"), nz(s.location())),
                row(I18n.t("Motif"), reason));
        return new Confirmation(I18n.t("Prendre ce rendez-vous ?"), details, () -> {
            if (appointments.isSlotTaken(s.id(), date, time)) return "FAILED: the time was just taken by someone else.";
            String ref;
            try {
                ref = appointments.create(user.id(), s.id(), date, time, s.durationMin(), reason, null);
            } catch (dao.BookingRuleException rule) {
                return "FAILED: " + rule.getMessage();
            }
            model.ServiceRules rules = new dao.ServiceSettingsDao().rules(s.id());
            return "Booked: " + ref + (rules.autoConfirm() ? " (confirmed at once by the service)." : " (pending until the service confirms).")
                    + (rules.hasInstructions() ? " Instructions from the service (tell the student): " + rules.instructions().strip() : "");
        });
    }

    private Outcome myAppointments() throws Exception {
        StringBuilder b = new StringBuilder();
        for (Appointment a : appointments.findByStudent(user.id())) b.append(line(a, false)).append('\n');
        return ok(b.length() == 0 ? "No appointment." : b.toString());
    }

    private Outcome cancel(Map<String, Object> in) throws Exception {
        String ref = text(in, "reference", 20).toUpperCase(Locale.ROOT);
        Appointment a = appointments.findByStudent(user.id()).stream()
                .filter(x -> ref.equalsIgnoreCase(x.reference())).findFirst().orElse(null);
        if (a == null) return fail("No appointment " + ref + " for this student.");
        if (a.status() != AppointmentStatus.PENDING && a.status() != AppointmentStatus.CONFIRMED) {
            return fail("Only pending or confirmed appointments can be cancelled (this one is " + a.status() + ").");
        }
        try {
            dao.BookingRules.checkCancel(a);                                  // the service's cancellation deadline
        } catch (dao.BookingRuleException rule) {
            return fail("Refused by the service's rules: " + rule.getMessage());
        }
        return new Confirmation(I18n.t("Annuler ce rendez-vous ?"), List.of(
                row(I18n.t("Référence"), a.reference()),
                row(I18n.t("Service"), a.serviceName()),
                row(I18n.t("Date"), a.date().format(I18n.date("EEEE d MMMM yyyy")) + " · " + a.startTime().format(HM))),
                () -> {
                    try {
                        return appointments.cancelByStudent(a.id(), user.id()) > 0 ? "Cancelled: " + a.reference() : "FAILED: it can no longer be cancelled.";
                    } catch (dao.BookingRuleException rule) {
                        return "FAILED: " + rule.getMessage();
                    }
                });
    }

    private Outcome myRequests() throws Exception {
        StringBuilder b = new StringBuilder();
        for (Request r : requests.findByStudent(user.id())) {
            b.append("#").append(r.id()).append(" | ").append(r.serviceName()).append(" | ").append(r.subject())
             .append(" | ").append(r.status()).append(" | sent ").append(r.createdAt().toLocalDate())
             .append(r.response() == null || r.response().isBlank() ? "" : " | reply: " + r.response()).append('\n');
        }
        return ok(b.length() == 0 ? "No request." : b.toString());
    }

    private Outcome searchFaq(Map<String, Object> in) throws Exception {
        List<String> words = new ArrayList<>();
        for (String w : normalize(text(in, "query", 200)).split("[^a-z0-9]+")) if (w.length() >= 3) words.add(w);
        List<Faq> all = faqs.published();
        List<Faq> hits = all.stream().filter(f -> {
            String hay = normalize(f.question() + " " + f.answer() + " " + f.serviceName());
            return words.stream().anyMatch(hay::contains);
        }).toList();
        List<Faq> shown = hits.isEmpty() ? all : hits;
        StringBuilder b = new StringBuilder(hits.isEmpty() ? "No direct match; all published questions:\n" : "");
        shown.stream().limit(25).forEach(f -> b.append("[").append(f.serviceName()).append("] Q: ").append(f.question())
                .append("\nA: ").append(f.answer()).append('\n'));
        return ok(shown.isEmpty() ? "No published question." : b.toString());
    }

    private Outcome sendRequest(Map<String, Object> in) throws Exception {
        Service s = activeService(intArg(in, "service_id"));
        String subject = text(in, "subject", 120);
        String message = text(in, "message", 2000);
        return new Confirmation(I18n.t("Envoyer cette demande ?"), List.of(
                row(I18n.t("Service"), s.name()),
                row(I18n.t("Objet"), subject),
                row(I18n.t("Message"), message)),
                () -> requests.create(user.id(), s.id(), subject, message) > 0 ? "Sent to " + s.name() + "." : "FAILED.");
    }

    // ---------- manager / admin ----------
    private Outcome listAppointments(Map<String, Object> in) throws Exception {
        List<Appointment> list;
        if (managesService() && user.serviceId() != null) list = appointments.findByService(user.serviceId());
        else if (user.role() == Role.ADMIN) list = appointments.findAll();
        else return fail("Not available for this role.");
        LocalDate date = optDate(in, "date");
        AppointmentStatus status = optEnum(in, "status", AppointmentStatus.class);
        Integer serviceId = in.get("service_id") == null ? null : intArg(in, "service_id");
        List<Appointment> shown = list.stream()
                .filter(a -> date == null || a.date().equals(date))
                .filter(a -> status == null || a.status() == status)
                .filter(a -> serviceId == null || a.serviceId() == serviceId)
                .filter(a -> date != null || status != null || !a.date().isBefore(LocalDate.now()))   // default: upcoming
                .sorted((x, y) -> x.date().equals(y.date()) ? x.startTime().compareTo(y.startTime()) : x.date().compareTo(y.date()))
                .limit(40).toList();
        StringBuilder b = new StringBuilder();
        shown.forEach(a -> b.append(line(a, true)).append('\n'));
        return ok(shown.isEmpty() ? "No appointment matches." : b.toString());
    }

    private Outcome setStatus(Map<String, Object> in) throws Exception {
        String ref = text(in, "reference", 20).toUpperCase(Locale.ROOT);
        AppointmentStatus target = enumArg(in, "status", AppointmentStatus.class);
        Appointment a = appointments.findByService(user.serviceId()).stream()
                .filter(x -> ref.equalsIgnoreCase(x.reference())).findFirst().orElse(null);
        if (a == null) return fail("No appointment " + ref + " in this service.");
        boolean allowed = switch (target) {
            case CONFIRMED -> a.status() == AppointmentStatus.PENDING;
            case CANCELLED -> a.status() == AppointmentStatus.PENDING || a.status() == AppointmentStatus.CONFIRMED;
            case DONE, ABSENT -> a.status() == AppointmentStatus.CONFIRMED || a.status() == AppointmentStatus.IN_PROGRESS
                                 || a.status() == AppointmentStatus.PENDING;
            default -> false;
        };
        if (!allowed) return fail("Cannot change " + a.status() + " to " + target + ".");
        String title = switch (target) {
            case CONFIRMED -> I18n.t("Confirmer ce rendez-vous ?");
            case CANCELLED -> I18n.t("Refuser ce rendez-vous ? L'étudiant verra qu'il est annulé.");
            case DONE -> I18n.t("Marquer ce rendez-vous comme terminé ?");
            default -> I18n.t("Marquer l'étudiant absent ?");
        };
        return new Confirmation(title, List.of(
                row(I18n.t("Référence"), a.reference()),
                row(I18n.t("Étudiant"), a.studentName()),
                row(I18n.t("Date"), a.date().format(I18n.date("EEEE d MMMM yyyy")) + " · " + a.startTime().format(HM)),
                row(I18n.t("Motif"), nz(a.reason())),
                row(I18n.t("Nouveau statut"), target.label())),
                () -> {
                    appointments.updateStatus(a.id(), target);
                    return "Done: " + a.reference() + " is now " + target + ". The student is notified.";
                });
    }

    private Outcome listRequests(Map<String, Object> in) throws Exception {
        RequestStatus status = optEnum(in, "status", RequestStatus.class);
        StringBuilder b = new StringBuilder();
        requests.findByService(user.serviceId()).stream()
                .filter(r -> status == null || r.status() == status).limit(30)
                .forEach(r -> b.append("id=").append(r.id()).append(" | ").append(r.studentName()).append(" | ")
                        .append(r.status()).append(" | ").append(r.createdAt().toLocalDate()).append(" | subject: ")
                        .append(r.subject()).append(" | message: ").append(r.message())
                        .append(r.response() == null || r.response().isBlank() ? "" : " | reply: " + r.response()).append('\n'));
        return ok(b.length() == 0 ? "No request." : b.toString());
    }

    private Outcome answerRequest(Map<String, Object> in) throws Exception {
        int id = intArg(in, "request_id");
        RequestStatus decision = enumArg(in, "decision", RequestStatus.class);
        if (decision == RequestStatus.NEW) throw new IllegalArgumentException("decision must be ACCEPTED, REJECTED or IN_REVIEW");
        String reply = text(in, "reply", 2000);
        Request r = requests.findByService(user.serviceId()).stream().filter(x -> x.id() == id).findFirst().orElse(null);
        if (r == null) return fail("No request " + id + " in this service.");
        if (r.status() == RequestStatus.ACCEPTED || r.status() == RequestStatus.REJECTED) {
            return fail("This request is already " + r.status() + ".");
        }
        return new Confirmation(I18n.t("Envoyer cette réponse ?"), List.of(
                row(I18n.t("Étudiant"), r.studentName()),
                row(I18n.t("Objet"), r.subject()),
                row(I18n.t("Décision"), decision.label()),
                row(I18n.t("Réponse"), reply)),
                () -> requests.respond(r.id(), user.serviceId(), decision, reply) > 0
                        ? "Answered request " + r.id() + " (" + decision + "). The student is notified." : "FAILED.");
    }

    private Outcome postAnnouncement(Map<String, Object> in) throws Exception {
        if (user.role() == Role.STUDENT) return fail("Only for managers and administrators.");
        Integer ownService = managesService() ? user.serviceId() : null;
        if (managesService() && ownService == null) return fail("No service linked to this account.");
        String title = text(in, "title", 120);
        String body = text(in, "body", 1000);
        String audience = text(in, "audience", 10).toUpperCase(Locale.ROOT);
        if (!audience.equals(Announcement.ALL) && !audience.equals(Announcement.SERVICE)) {
            throw new IllegalArgumentException("audience must be ALL or SERVICE");
        }
        boolean important = Boolean.TRUE.equals(in.get("important"));
        Integer audienceService = null;
        String audienceLabel = I18n.t("Tous les étudiants");
        if (audience.equals(Announcement.SERVICE)) {
            audienceService = ownService != null ? ownService : intArg(in, "service_id");
            Service s = services.findById(audienceService);
            if (s == null) return fail("Unknown service.");
            audienceLabel = I18n.t("Étudiants · ") + s.name();
        }
        int count = announcements.countRecipients(audience, audienceService);
        if (count == 0) return fail("No student would receive it with this audience.");
        Integer svc = audienceService;
        return new Confirmation(I18n.t("Envoyer cette annonce ?"), List.of(
                row(I18n.t("Titre"), title),
                row(I18n.t("Message"), body),
                row(I18n.t("Destinataires"), audienceLabel + " (" + I18n.plural(count, "{0} étudiant", "{0} étudiants") + ")"),
                row(I18n.t("Importante"), important ? I18n.t("Oui") : I18n.t("Non"))),
                () -> "Sent to " + announcements.send(user.id(), ownService, audience, svc, title, body, important) + " students.");
    }

    private Outcome stats() throws Exception {
        AdminDao.ReportFigures f = admin.reportFigures();
        StringBuilder b = new StringBuilder("All appointments: total " + f.total() + ", confirmed " + f.confirmed()
                + ", pending " + f.pending() + ", cancelled " + f.cancelled() + "\nToday per service:\n");
        for (AdminDao.ServiceOverview s : admin.servicesOverview(LocalDate.now())) {
            b.append(s.name()).append(s.active() ? "" : " (inactive)").append(": ").append(s.booked()).append("/")
             .append(s.capacity()).append(" booked, manager ").append(s.manager() == null ? "none" : s.manager()).append('\n');
        }
        return ok(b.toString());
    }

    // =====================================================================
    // Helpers
    // =====================================================================
    private Service activeService(int id) throws Exception {
        Service s = services.findById(id);
        if (s == null || !s.active()) throw new IllegalArgumentException("No active service with id " + id + ". Call list_services.");
        return s;
    }

    private static String line(Appointment a, boolean withStudent) {
        return a.reference() + " | " + (withStudent ? a.studentName() + " | " : "") + a.serviceName() + " | "
                + a.date() + " " + a.startTime().format(HM) + " | " + a.status() + " | reason: " + nz(a.reason());
    }

    private static String[] row(String label, String value) { return new String[]{label, value}; }

    private static String nz(String s) { return s == null ? "" : s; }

    private static int intArg(Map<String, Object> in, String key) {
        Object v = in.get(key);
        if (v instanceof Number n) return n.intValue();
        if (v instanceof String s) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                // falls through
            }
        }
        throw new IllegalArgumentException(key + " must be an integer");
    }

    private static String text(Map<String, Object> in, String key, int max) {
        Object v = in.get(key);
        String s = v == null ? "" : v.toString().strip();
        if (s.isEmpty()) throw new IllegalArgumentException(key + " is required");
        if (s.length() > max) throw new IllegalArgumentException(key + " is too long (max " + max + " characters)");
        return s;
    }

    private static LocalDate date(Map<String, Object> in, String key) {
        try {
            return LocalDate.parse(text(in, key, 10), ISO_DATE);
        } catch (java.time.DateTimeException ex) {
            throw new IllegalArgumentException(key + " must be YYYY-MM-DD");
        }
    }

    private static LocalDate optDate(Map<String, Object> in, String key) {
        Object v = in.get(key);
        return v == null || v.toString().isBlank() ? null : date(in, key);
    }

    private static LocalTime time(Map<String, Object> in, String key) {
        try {
            return LocalTime.parse(text(in, key, 5), HM);
        } catch (java.time.DateTimeException ex) {
            throw new IllegalArgumentException(key + " must be HH:mm");
        }
    }

    private static <E extends Enum<E>> E enumArg(Map<String, Object> in, String key, Class<E> type) {
        try {
            return Enum.valueOf(type, text(in, key, 20).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(key + " has an unknown value");
        }
    }

    private static <E extends Enum<E>> E optEnum(Map<String, Object> in, String key, Class<E> type) {
        Object v = in.get(key);
        return v == null || v.toString().isBlank() ? null : enumArg(in, key, type);
    }

    private static String normalize(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }
}
