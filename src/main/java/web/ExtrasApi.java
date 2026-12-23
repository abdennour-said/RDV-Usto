package web;

import dao.AppointmentDao;
import dao.FaqDao;
import dao.RatingDao;
import dao.ReceiptCodes;
import dao.ServiceDao;
import dao.ServiceSettingsDao;
import dao.UserDao;
import model.Appointment;
import model.AppointmentStatus;
import model.Faq;
import model.Role;
import model.Service;
import model.ServiceRules;
import model.StudentProfile;
import model.User;
import ui.common.Brand;
import ui.common.I18n;
import ui.common.QrCode;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static web.Views.map;

/**
 * The details the phone shows like the desktop: the university's logo, the profile with the avatar, the
 * appearance (theme and colour), the FAQ, an appointment's details with its QR receipt, the manager's
 * dashboard, and the administrator's appointments and services.
 */
final class ExtrasApi {
    private ExtrasApi() {}

    private static final AppointmentDao appointments = new AppointmentDao();
    private static final UserDao users = new UserDao();
    private static final Set<String> MODES = Set.of("LIGHT", "DARK");
    private static final Set<String> ACCENTS = Set.of("BLEU", "VERT", "BORDEAUX", "BRUN");

    static Object handle(WebRequest r) throws Exception {
        switch (r.method + " " + r.path) {
            // ---------------- open to everyone (the login page shows them)
            case "GET /brand":
                return map("name", Brand.fullName(), "short", Brand.shortName());
            case "GET /brand/logo":
                return new WebServer.Binary("image/png", logoPng(256), 3600);
            // ---------------- any signed-in user
            case "GET /profile":
                return profile(r.user());
            case "GET /avatar": {
                byte[] png = users.avatar(r.user().id());
                if (png == null) throw WebError.notFound();
                return new WebServer.Binary("image/png", png, 0);
            }
            case "POST /appearance": {
                String mode = r.text("mode", 10), accent = r.text("accent", 10);
                if (!MODES.contains(mode) || !ACCENTS.contains(accent)) throw WebError.bad(I18n.t("Requête invalide."));
                users.saveAppearance(r.user().id(), mode, accent);
                return null;
            }
            case "GET /faq":
                r.user();
                return map("items", new FaqDao().published().stream().map(ExtrasApi::faq).toList());
            // ---------------- student
            case "GET /student/appointment":
                return studentAppointment(r);
            case "GET /student/qr":
                return qr(r);
            // ---------------- managers
            case "GET /manager/dashboard":
                return dashboard(r);
            // ---------------- administrator
            case "GET /admin/appointments":
                return adminAppointments(r);
            case "GET /admin/services":
                return adminServices(r);
            default:
                return WebServer.NOT_MINE;
        }
    }

    // =====================================================================
    // Logo (also the phone's home-screen icons)
    // =====================================================================
    private static final Map<String, byte[]> PICTURES = new ConcurrentHashMap<>();

    /** The university's logo, square, transparent around it. */
    static byte[] logoPng(int size) {
        return PICTURES.computeIfAbsent("logo" + size, k -> {
            BufferedImage logo = Brand.logoImage();
            BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            if (logo != null) draw(img, logo, 0);
            return png(img);
        });
    }

    /**
     * A home-screen icon: the logo on a white square ({@code margin} = the empty border, as a part of the
     * side; Android's round icons need more). iOS and Android round the corners themselves.
     */
    static byte[] iconPng(int size, double margin) {
        return PICTURES.computeIfAbsent("icon" + size + "-" + margin, k -> {
            BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, size, size);
            g.dispose();
            BufferedImage logo = Brand.logoImage();
            if (logo != null) draw(img, logo, margin);
            return png(img);
        });
    }

    private static void draw(BufferedImage into, BufferedImage logo, double margin) {
        Graphics2D g = into.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int n = into.getWidth(), box = (int) Math.round(n * (1 - 2 * margin));
        double scale = Math.min((double) box / logo.getWidth(), (double) box / logo.getHeight());
        int w = (int) Math.round(logo.getWidth() * scale), h = (int) Math.round(logo.getHeight() * scale);
        g.drawImage(logo, (n - w) / 2, (n - h) / 2, w, h, null);
        g.dispose();
    }

    private static byte[] png(BufferedImage img) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (Exception e) {
            return new byte[0];
        }
    }

    // =====================================================================
    // Profile, FAQ
    // =====================================================================
    private static Object profile(User me) throws Exception {
        Map<String, Object> v = Views.user(me);
        String[] look = users.appearance(me.id());
        v.put("mode", look[0] == null ? "LIGHT" : look[0]);
        v.put("accent", look[1] == null ? "BLEU" : look[1]);
        v.put("hasAvatar", users.avatar(me.id()) != null);
        if (me.role() == Role.STUDENT) {
            StudentProfile p = users.profile(me.id());
            if (p != null) {
                v.put("number", p.studentNumber());
                v.put("faculty", I18n.data(p.faculty()));
                v.put("level", I18n.data(p.studyLevel()));
                v.put("phone", p.phone());
                v.put("personalEmail", p.personalEmail());
            }
        }
        return v;
    }

    private static Map<String, Object> faq(Faq f) {
        return map("id", f.id(), "service", f.serviceName() == null ? I18n.t("Général") : I18n.data(f.serviceName()),
                "question", I18n.data(f.question()), "answer", I18n.data(f.answer()));
    }

    // =====================================================================
    // Student: one appointment, its QR receipt
    // =====================================================================
    private static Appointment mine(WebRequest r) throws Exception {
        User me = r.user(Role.STUDENT);
        Appointment a = appointments.findById(r.integer("id"));
        if (a == null || a.studentId() != me.id()) throw WebError.notFound();   // only one's own
        return a;
    }

    private static Object studentAppointment(WebRequest r) throws Exception {
        Appointment a = mine(r);
        Map<String, Object> v = Views.appointment(a);
        Service s = new ServiceDao().findById(a.serviceId());
        ServiceRules rules = new ServiceSettingsDao().rules(a.serviceId());
        v.put("location", s == null ? null : I18n.data(s.location()));
        v.put("instructions", rules.hasInstructions() ? rules.instructions().strip() : null);
        v.put("canCancel", StudentApi.canCancel(a));
        boolean receipt = a.status() == AppointmentStatus.CONFIRMED || a.status() == AppointmentStatus.PENDING
                || a.status() == AppointmentStatus.IN_PROGRESS;
        v.put("code", receipt ? new ReceiptCodes().code(a) : null);
        var rating = new RatingDao().forAppointment(a.id());
        v.put("rated", rating != null);
        v.put("rating", rating == null ? null : map("stars", rating.stars(), "comment", rating.comment()));
        v.put("canRate", rating == null && a.status() == AppointmentStatus.DONE);
        v.put("canReceipt", a.status() != AppointmentStatus.CANCELLED);
        v.put("canCalendar", a.status() != AppointmentStatus.CANCELLED && !a.date().isBefore(LocalDate.now()));
        return v;
    }

    /** The receipt's QR code as a picture (SVG: sharp at any size). */
    private static Object qr(WebRequest r) throws Exception {
        String code = new ReceiptCodes().code(mine(r));
        boolean[][] m = QrCode.encode(code);
        int n = m.length, quiet = 2;
        StringBuilder path = new StringBuilder();
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) if (m[y][x]) path.append('M').append(x + quiet).append(' ').append(y + quiet).append("h1v1h-1z");
        }
        int side = n + 2 * quiet;
        String svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 " + side + " " + side + "\" shape-rendering=\"crispEdges\">"
                + "<rect width=\"100%\" height=\"100%\" fill=\"#fff\"/><path fill=\"#000\" d=\"" + path + "\"/></svg>";
        return new WebServer.Binary("image/svg+xml", svg.getBytes(StandardCharsets.UTF_8), 0);
    }

    // =====================================================================
    // Manager: dashboard of the chosen service
    // =====================================================================
    private static Object dashboard(WebRequest r) throws Exception {
        User me = r.user(Role.MANAGER, Role.DEPT_MANAGER);
        Service s = ManagerApi.current(r, me);
        if (s == null) return map("service", null);
        List<Appointment> all = appointments.findByService(s.id());
        LocalDate today = LocalDate.now();
        int todayCount = 0, done = 0, absent = 0, pending = 0, cancelled = 0;
        List<Map<String, Object>> next = new ArrayList<>();
        Map<LocalDate, Integer> week = new LinkedHashMap<>();
        for (int i = 0; i < 7; i++) week.put(today.plusDays(i), 0);
        for (Appointment a : all) {
            if (a.date().equals(today) && a.status() != AppointmentStatus.CANCELLED) todayCount++;
            if (a.status() == AppointmentStatus.PENDING && !a.date().isBefore(today)) pending++;
            if (!a.date().isBefore(today.minusDays(30)) && !a.date().isAfter(today)) {
                if (a.status() == AppointmentStatus.DONE) done++;
                if (a.status() == AppointmentStatus.ABSENT) absent++;
                if (a.status() == AppointmentStatus.CANCELLED) cancelled++;
            }
            if (week.containsKey(a.date()) && a.status() != AppointmentStatus.CANCELLED) week.merge(a.date(), 1, Integer::sum);
        }
        all.stream().filter(Views::upcoming).filter(a -> a.status() != AppointmentStatus.CANCELLED)
                .sorted((x, y) -> x.date().atTime(x.startTime()).compareTo(y.date().atTime(y.startTime())))
                .limit(5).forEach(a -> next.add(ManagerApi.withActions(a)));
        RatingDao.Summary rating = new RatingDao().summary(s.id());
        int presence = done + absent == 0 ? 100 : Math.round(100f * done / (done + absent));
        List<Map<String, Object>> days = new ArrayList<>();
        java.time.format.DateTimeFormatter wd = java.time.format.DateTimeFormatter.ofPattern("EEE", I18n.locale());
        week.forEach((d, c) -> days.add(map("label", d.equals(today) ? I18n.t("Auj.") : d.format(wd), "count", c, "date", d.toString())));
        return map("service", I18n.data(s.name()), "today", todayCount, "pending", pending, "presence", presence,
                "cancelled", cancelled, "done", done, "absent", absent, "week", days, "next", next,
                "rating", rating.count() == 0 ? null : map("average", Math.round(rating.average() * 10) / 10.0, "count", rating.count()));
    }

    // =====================================================================
    // Administrator: appointments of a day, services
    // =====================================================================
    private static Object adminAppointments(WebRequest r) throws Exception {
        r.user(Role.ADMIN);
        LocalDate day = r.optDate("date");
        LocalDate d = day == null ? LocalDate.now() : day;
        List<Map<String, Object>> items = appointments.findAll().stream().filter(a -> a.date().equals(d))
                .sorted((x, y) -> x.startTime().compareTo(y.startTime())).map(Views::appointment).toList();
        return map("date", d.toString(), "day", Views.day(d), "items", items);
    }

    private static Object adminServices(WebRequest r) throws Exception {
        r.user(Role.ADMIN);
        List<Appointment> all = appointments.findAll();
        LocalDate today = LocalDate.now();
        RatingDao ratings = new RatingDao();
        List<Map<String, Object>> items = new ArrayList<>();
        for (Service s : new ServiceDao().findAll()) {
            Map<String, Object> v = Views.service(s);
            v.put("upcoming", all.stream().filter(a -> a.serviceId() == s.id() && !a.date().isBefore(today)
                    && a.status() != AppointmentStatus.CANCELLED).count());
            RatingDao.Summary sum = ratings.summary(s.id());
            v.put("rating", sum.count() == 0 ? null : Math.round(sum.average() * 10) / 10.0);
            items.add(v);
        }
        return map("items", items);
    }
}
