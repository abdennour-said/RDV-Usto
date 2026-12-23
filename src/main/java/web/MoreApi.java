package web;

import dao.AdminDao;
import dao.AnnouncementDao;
import dao.AppointmentDao;
import dao.AvailabilityDao;
import dao.DepartmentDao;
import dao.FaqDao;
import dao.RatingDao;
import dao.ServiceDao;
import dao.ServiceSettingsDao;
import model.Announcement;
import model.Appointment;
import model.AppointmentStatus;
import model.Availability;
import model.Rating;
import model.Role;
import model.Service;
import model.User;
import ui.common.CalendarFile;
import ui.common.I18n;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static web.Views.map;

/**
 * The desktop screens the phone did not have yet: add an appointment to the calendar and rate it (student);
 * statistics, availabilities, announcements and the service's FAQ (managers); departments, managers,
 * reports and announcements (administrator). All read-only except the student's rating.
 */
final class MoreApi {
    private MoreApi() {}

    private static final AppointmentDao appointments = new AppointmentDao();

    static Object handle(WebRequest r) throws Exception {
        switch (r.method + " " + r.path) {
            case "GET /student/ics":       return ics(r);
            case "POST /student/rate":     return rate(r);
            case "GET /student/receipt":   return receipt(r);
            case "GET /student/reasons": {
                r.user(Role.STUDENT);
                Service s = new ServiceDao().findById(r.integer("service"));
                if (s == null) throw WebError.notFound();
                return map("items", java.util.Arrays.stream(ui.student.InfoStep.reasonsFor(s.name()))
                        .map(fr -> map("label", I18n.t(fr), "other", fr.equals("Autre demande"))).toList());
            }
            case "GET /manager/appointments": return managerAll(r);
            case "GET /admin/appointments/all": return adminAll(r);
            case "GET /announcements":     return announcements(r);
            case "GET /manager/stats":     return stats(r);
            case "GET /manager/availabilities": return availabilities(r);
            case "GET /manager/faq":       return serviceFaq(r);
            case "GET /admin/departments": return departments(r);
            case "GET /admin/managers":    return managers(r);
            case "GET /admin/reports":     return reports(r);
            default:                       return WebServer.NOT_MINE;
        }
    }

    // ---------------------------------------------------------------- student
    private static Appointment mine(WebRequest r) throws Exception {
        User me = r.user(Role.STUDENT);
        Appointment a = appointments.findById(r.integer("id"));
        if (a == null || a.studentId() != me.id()) throw WebError.notFound();
        return a;
    }

    /** The .ics file: the phone offers to add the appointment to its calendar (same file as the desktop). */
    private static Object ics(WebRequest r) throws Exception {
        Appointment a = mine(r);
        Service s = new ServiceDao().findById(a.serviceId());
        String text = CalendarFile.ics(a, s, new ServiceSettingsDao().rules(a.serviceId()),
                ZonedDateTime.now(ZoneId.of("Africa/Algiers")));
        return new WebServer.Binary("text/calendar", text.getBytes(StandardCharsets.UTF_8), 0);
    }

    /** The appointment's PDF receipt (the desktop's Justificatif, same page and electronic seal). */
    private static Object receipt(WebRequest r) throws Exception {
        Appointment a = mine(r);
        if (a.status() == AppointmentStatus.CANCELLED) throw WebError.bad(I18n.t("Ce rendez-vous est annulé."));
        Service s = new ServiceDao().findById(a.serviceId());
        model.ServiceRules rules = new ServiceSettingsDao().rules(a.serviceId());
        model.StudentProfile p = new dao.UserDao().profile(a.studentId());
        String code = new dao.ReceiptCodes().code(a);
        java.awt.image.BufferedImage page = ui.common.Receipt.page(new ui.common.Receipt.Data(a, s, rules, p, java.time.LocalDateTime.now(), code));
        if ("image".equals(r.opt("format"))) {                    // shown inside the phone app
            java.awt.image.BufferedImage rgb = new java.awt.image.BufferedImage(page.getWidth(), page.getHeight(), java.awt.image.BufferedImage.TYPE_INT_RGB);
            java.awt.Graphics2D g = rgb.createGraphics();
            g.setColor(java.awt.Color.WHITE);
            g.fillRect(0, 0, rgb.getWidth(), rgb.getHeight());
            g.drawImage(page, 0, 0, null);
            g.dispose();
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(rgb, "jpg", out);
            return new WebServer.Binary("image/jpeg", out.toByteArray(), 0);
        }
        java.io.File tmp = java.io.File.createTempFile("receipt-", ".pdf");
        try {
            ui.common.Receipt.writePdf(page, tmp, I18n.f("Justificatif {0}", a.reference()));
            return new WebServer.Binary("application/pdf", java.nio.file.Files.readAllBytes(tmp.toPath()), 0);
        } finally {
            tmp.delete();
        }
    }

    /** Every appointment of the manager's service (for the list, calendar, week and board views). */
    private static Object managerAll(WebRequest r) throws Exception {
        User me = r.user(Role.MANAGER, Role.DEPT_MANAGER);
        Service s = ManagerApi.current(r, me);
        if (s == null) return map("items", List.of());
        LocalDate from = LocalDate.now().minusDays(60), to = LocalDate.now().plusDays(120);
        return map("service", I18n.data(s.name()), "items", appointments.findByService(s.id()).stream()
                .filter(a -> !a.date().isBefore(from) && !a.date().isAfter(to)).map(ManagerApi::withActions).toList());
    }

    private static Object adminAll(WebRequest r) throws Exception {
        r.user(Role.ADMIN);
        LocalDate from = LocalDate.now().minusDays(60), to = LocalDate.now().plusDays(120);
        return map("items", appointments.findAll().stream().filter(a -> !a.date().isBefore(from) && !a.date().isAfter(to))
                .map(Views::appointment).toList());
    }

    private static Object rate(WebRequest r) throws Exception {
        Appointment a = mine(r);
        new RatingDao().rate(a.id(), a.studentId(), r.integer("stars"), r.optText("comment", 500));
        return null;
    }

    // ---------------------------------------------------------------- announcements (sent from the desktop)
    private static Object announcements(WebRequest r) throws Exception {
        User me = r.user(Role.MANAGER, Role.DEPT_MANAGER, Role.ADMIN);
        AnnouncementDao dao = new AnnouncementDao();
        List<Announcement> list;
        if (me.role() == Role.ADMIN) list = dao.history(null);
        else if (me.role() == Role.DEPT_MANAGER && new DepartmentDao().departmentOfUser(me.id()) != null)
            list = dao.historyDepartment(new DepartmentDao().departmentOfUser(me.id()));
        else {
            Service s = ManagerApi.current(r, me);
            list = s == null ? List.of() : dao.history(s.id());
        }
        return map("items", list.stream().limit(40).map(a -> map("id", a.id(), "title", a.title(), "body", a.body(),
                "important", a.important(), "audience", I18n.t(a.audienceLabel().startsWith("Étudiants · ")
                        ? "Étudiants" : a.audienceLabel()) + (a.audienceServiceName() != null ? " · " + I18n.data(a.audienceServiceName()) : ""),
                "sender", I18n.data(a.sender()), "author", a.authorName(), "recipients", a.recipients(),
                "read", a.readCount(), "when", Views.when(a.createdAt()))).toList());
    }

    // ---------------------------------------------------------------- managers
    /** Like the desktop's Statistiques: ratings (spread and latest comments), and the last 8 weeks by status. */
    private static Object stats(WebRequest r) throws Exception {
        User me = r.user(Role.MANAGER, Role.DEPT_MANAGER);
        Service s = ManagerApi.current(r, me);
        if (s == null) return map("service", null);
        RatingDao.Summary sum = new RatingDao().summary(s.id());
        List<Map<String, Object>> latest = new ArrayList<>();
        for (Rating x : sum.latest()) latest.add(map("stars", x.stars(), "comment", x.comment(), "student", x.studentName(),
                "when", Views.when(x.createdAt())));
        LocalDate today = LocalDate.now();
        LocalDate from = today.minusWeeks(7).with(java.time.DayOfWeek.MONDAY);
        Map<LocalDate, int[]> weeks = new LinkedHashMap<>();          // done, absent, cancelled, other
        for (LocalDate w = from; !w.isAfter(today); w = w.plusWeeks(1)) weeks.put(w, new int[4]);
        Map<String, Integer> reasons = new LinkedHashMap<>();
        int total = 0, done = 0, absent = 0, cancelled = 0;
        for (Appointment a : appointments.findByService(s.id())) {
            if (a.date().isBefore(from) || a.date().isAfter(today)) continue;
            int[] w = weeks.get(a.date().with(java.time.DayOfWeek.MONDAY));
            if (w == null) continue;
            total++;
            switch (a.status()) {
                case DONE -> { w[0]++; done++; }
                case ABSENT -> { w[1]++; absent++; }
                case CANCELLED -> { w[2]++; cancelled++; }
                default -> w[3]++;
            }
            if (a.reason() != null && !a.reason().isBlank()) reasons.merge(a.reason().strip(), 1, Integer::sum);
        }
        DateTimeFormatter dm = DateTimeFormatter.ofPattern("d MMM", I18n.locale());
        List<Map<String, Object>> w = new ArrayList<>();
        weeks.forEach((d, c) -> w.add(map("label", d.format(dm), "done", c[0], "absent", c[1], "cancelled", c[2], "other", c[3])));
        List<Map<String, Object>> top = reasons.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(5)
                .map(e -> map("reason", e.getKey(), "count", e.getValue())).toList();
        return map("service", I18n.data(s.name()), "total", total, "done", done, "absent", absent, "cancelled", cancelled,
                "presence", done + absent == 0 ? 100 : Math.round(100f * done / (done + absent)), "weeks", w, "reasons", top,
                "rating", map("count", sum.count(), "average", Math.round(sum.average() * 10) / 10.0,
                        "perStar", sum.perStar(), "latest", latest));
    }

    /** The opening windows of the next 14 days, with how many places are taken (read-only on the phone). */
    private static Object availabilities(WebRequest r) throws Exception {
        User me = r.user(Role.MANAGER, Role.DEPT_MANAGER);
        Service s = ManagerApi.current(r, me);
        if (s == null) return map("service", null);
        AvailabilityDao dao = new AvailabilityDao();
        LocalDate today = LocalDate.now();
        Map<LocalDate, List<Map<String, Object>>> days = new LinkedHashMap<>();
        for (Availability a : dao.findByService(s.id(), today, today.plusDays(13))) {
            int slots = Math.max(1, (int) java.time.Duration.between(a.startTime(), a.endTime()).toMinutes() / Math.max(5, s.durationMin()));
            int places = slots * Math.max(1, a.capacity());
            int booked = dao.countBookings(s.id(), a.slotDate(), a.startTime(), a.endTime());
            days.computeIfAbsent(a.slotDate(), k -> new ArrayList<>()).add(map("start", a.startTime().format(Views.HM),
                    "end", a.endTime().format(Views.HM), "capacity", a.capacity(), "places", places, "booked", booked,
                    "blocked", a.blocked()));
        }
        List<Map<String, Object>> out = new ArrayList<>();
        days.forEach((d, l) -> out.add(map("date", d.toString(), "day", Views.day(d), "windows", l)));
        return map("service", I18n.data(s.name()), "days", out);
    }

    private static Object serviceFaq(WebRequest r) throws Exception {
        User me = r.user(Role.MANAGER, Role.DEPT_MANAGER);
        Service s = ManagerApi.current(r, me);
        if (s == null) return map("service", null, "items", List.of());
        return map("service", I18n.data(s.name()), "items", new FaqDao().forService(s.id()).stream()
                .map(f -> map("id", f.id(), "question", I18n.data(f.question()), "answer", I18n.data(f.answer()),
                        "published", f.published())).toList());
    }

    // ---------------------------------------------------------------- administrator
    private static Object departments(WebRequest r) throws Exception {
        r.user(Role.ADMIN);
        return map("items", new DepartmentDao().summaries().stream().map(d -> map("id", d.department().id(),
                "name", I18n.data(d.department().name()), "description", I18n.data(d.department().description()),
                "active", d.department().active(), "services", d.services(), "students", d.students(),
                "managers", d.managers())).toList());
    }

    private static Object managers(WebRequest r) throws Exception {
        r.user(Role.ADMIN);
        return map("items", new AdminDao().managers().stream().map(m -> map("id", m.id(), "name", m.fullName(),
                "email", m.email(), "active", m.active(), "service", m.serviceName() == null ? null : I18n.data(m.serviceName()))).toList());
    }

    /** Like the desktop's Rapports: totals, the last 6 months, and each service's share. */
    private static Object reports(WebRequest r) throws Exception {
        r.user(Role.ADMIN);
        AdminDao admin = new AdminDao();
        AdminDao.ReportFigures f = admin.reportFigures();
        List<Map<String, Object>> months = admin.monthlyCounts(6).stream().map(m -> map("label",
                m.month().getMonth().getDisplayName(TextStyle.SHORT, I18n.locale()), "count", m.count())).toList();
        Map<Integer, Integer> per = new LinkedHashMap<>();
        for (Appointment a : appointments.findAll()) if (a.status() != AppointmentStatus.CANCELLED) per.merge(a.serviceId(), 1, Integer::sum);
        List<Map<String, Object>> services = new ArrayList<>();
        for (Service s : new ServiceDao().findAll()) services.add(map("name", I18n.data(s.name()), "count", per.getOrDefault(s.id(), 0)));
        services.sort((x, y) -> (int) y.get("count") - (int) x.get("count"));
        return map("total", f.total(), "confirmed", f.confirmed(), "pending", f.pending(), "cancelled", f.cancelled(),
                "months", months, "services", services);
    }
}
