package web;

import model.Appointment;
import model.AppointmentStatus;
import model.Notification;
import model.Request;
import model.Service;
import model.Ticket;
import model.User;
import ui.common.I18n;
import ui.common.NotificationText;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What the phone receives for an appointment, a request, a notification...: plain values (dates as
 * 2026-12-14, times as 09:30, statuses as their code) plus the texts already in the user's language
 * ("Dimanche 14 décembre", "Confirmé"), so the page only has to show them.
 */
final class Views {
    static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm");

    private Views() {}

    /** {"key": value, ...} in this order. */
    static Map<String, Object> map(Object... keyValues) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < keyValues.length; i += 2) m.put((String) keyValues[i], keyValues[i + 1]);
        return m;
    }

    /** "Dimanche 14 décembre", in the user's language. */
    static String day(LocalDate d) {
        String s = d.format(I18n.date("EEEE d MMMM"));
        return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(I18n.locale()) + s.substring(1);
    }

    /** "Aujourd'hui · 14:30", "Hier · 09:10", or "12 déc. · 09:10". */
    static String when(LocalDateTime t) {
        if (t == null) return "";
        LocalDate d = t.toLocalDate();
        String dayText = d.equals(LocalDate.now()) ? I18n.t("Aujourd'hui")
                : d.equals(LocalDate.now().minusDays(1)) ? I18n.t("Hier")
                : d.format(I18n.date("d MMM"));
        return dayText + " · " + t.format(HM);
    }

    static Map<String, Object> user(User u) {
        String first = u.fullName().strip();
        int space = first.indexOf(' ');
        return map("id", u.id(), "name", u.fullName(), "first", space > 0 ? first.substring(0, space) : first,
                "email", u.email(), "role", u.role().name(), "roleLabel", roleLabel(u.role()), "serviceId", u.serviceId());
    }

    static String roleLabel(model.Role r) {
        return switch (r) {
            case STUDENT -> I18n.t("Étudiant");
            case MANAGER -> I18n.t("Responsable de service");
            case DEPT_MANAGER -> I18n.t("Chef de département");
            case ADMIN -> I18n.t("Administrateur");
            case SUPPORT -> I18n.t("Support");
        };
    }

    static Map<String, Object> service(Service s) {
        return map("id", s.id(), "name", I18n.data(s.name()), "description", I18n.data(s.description()),
                "duration", s.durationMin(), "location", I18n.data(s.location()), "active", s.active());
    }

    static Map<String, Object> appointment(Appointment a) {
        return map("id", a.id(), "ref", a.reference(), "student", a.studentName(), "serviceId", a.serviceId(),
                "service", I18n.data(a.serviceName()), "date", a.date().toString(), "day", day(a.date()),
                "time", a.startTime().format(HM), "end", a.startTime().plusMinutes(a.durationMin()).format(HM),
                "duration", a.durationMin(), "reason", a.reason(), "status", a.status().name(),
                "statusLabel", a.status().label(), "upcoming", upcoming(a));
    }

    /** Still to come (today later, or a later day) and not cancelled / finished. */
    static boolean upcoming(Appointment a) {
        boolean future = a.date().isAfter(LocalDate.now())
                || (a.date().equals(LocalDate.now()) && a.startTime().plusMinutes(a.durationMin()).isAfter(java.time.LocalTime.now()));
        return future && (a.status() == AppointmentStatus.PENDING || a.status() == AppointmentStatus.CONFIRMED
                || a.status() == AppointmentStatus.IN_PROGRESS);
    }

    static Map<String, Object> request(Request r) {
        return map("id", r.id(), "student", r.studentName(), "serviceId", r.serviceId(), "service", I18n.data(r.serviceName()),
                "subject", r.subject(), "message", r.message(), "status", r.status().name(), "statusLabel", r.status().label(),
                "when", when(r.createdAt()), "reply", r.response());
    }

    static Map<String, Object> notification(Notification n) {
        return map("id", n.id(), "kind", n.kind(), "text", NotificationText.translate(n.message()),
                "detail", n.detail() == null ? null : NotificationText.translateDetail(n.detail().strip()),
                "when", when(n.createdAt()), "read", n.read(), "important", n.important());
    }

    static Map<String, Object> ticket(Ticket t) {
        return map("id", t.id(), "ref", t.reference(), "student", t.studentName(), "studentId", t.studentId(),
                "subject", t.subject(), "category", t.category().name(), "categoryLabel", t.category().label(),
                "status", t.status().name(), "statusLabel", t.status().label(), "assigned", t.assignedName(),
                "when", when(t.updatedAt()), "created", when(t.createdAt()), "needsAnswer", t.lastFromStudent() && t.status().open(),
                "messages", t.messages(), "fromAssistant", t.fromAssistant(), "transferred", t.transferredService());
    }
}
