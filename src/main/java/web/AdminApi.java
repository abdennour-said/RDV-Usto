package web;

import dao.AccountEventDao;
import dao.AdminDao;
import dao.AuditDao;
import model.Role;
import model.User;
import ui.common.I18n;

import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The super administrator's phone: today's figures, the services with their load, the users (with
 * their lock), and the audit log. Creating or editing users and services stays on the computer (long
 * forms); the one quick action here is unlocking an account blocked by wrong passwords, which is
 * written to the audit log like on the desktop.
 */
final class AdminApi {
    private static final AdminDao admin = new AdminDao();

    private AdminApi() {}

    static Object handle(WebRequest r) throws Exception {
        if (!r.path.startsWith("/admin/")) return WebServer.NOT_MINE;
        User me = r.user(Role.ADMIN);
        return switch (r.method + " " + r.path) {
            case "GET /admin/overview" -> overview();
            case "GET /admin/users" -> users(r);
            case "GET /admin/user" -> user(r.integer("id"));
            case "POST /admin/unlock" -> unlock(me, r.integer("id"));
            case "GET /admin/audit" -> audit(r);
            default -> throw WebError.notFound();
        };
    }

    private static Object overview() throws Exception {
        LocalDate today = LocalDate.now();
        AdminDao.ReportFigures f = admin.reportFigures();
        List<Map<String, Object>> services = admin.servicesOverview(today).stream().map(s -> Views.map(
                "id", s.id(), "name", I18n.data(s.name()), "active", s.active(), "manager", s.manager(),
                "booked", s.booked(), "capacity", s.capacity())).toList();
        List<Map<String, Object>> week = admin.activity(today.minusDays(6), today).stream().map(d -> Views.map(
                "date", d.day().toString(), "weekday", d.day().format(java.time.format.DateTimeFormatter.ofPattern("EEE", I18n.locale())), "booked", d.booked(),
                "honored", d.honored())).toList();
        return Views.map("day", Views.day(today), "today", admin.appointmentsOn(today),
                "total", f.total(), "confirmed", f.confirmed(), "pending", f.pending(), "cancelled", f.cancelled(),
                "students", admin.countUsers(Role.STUDENT), "managers", admin.countUsers(Role.MANAGER),
                "inactive", admin.countInactiveUsers(),
                "presence", Math.round(admin.presenceRate(today.minusDays(30), today) * 100),
                "services", services, "week", week);
    }

    private static Object users(WebRequest r) throws Exception {
        String q = r.opt("q") == null ? "" : r.opt("q").toLowerCase(Locale.ROOT);
        Role role = r.optChoice("role", Role.class);
        List<Map<String, Object>> items = admin.users().stream()
                .filter(u -> role == null || u.role() == role)
                .filter(u -> q.isEmpty() || (u.fullName() + " " + u.email()).toLowerCase(Locale.ROOT).contains(q))
                .limit(80)
                .map(u -> Views.map("id", u.id(), "name", u.fullName(), "email", u.email(), "role", u.role().name(),
                        "roleLabel", Views.roleLabel(u.role()), "active", u.active(),
                        "place", u.serviceName() != null ? I18n.data(u.serviceName()) : I18n.data(u.departmentName())))
                .toList();
        return Views.map("items", items);
    }

    private static Object user(int id) throws Exception {
        AdminDao.UserRow u = admin.users().stream().filter(x -> x.id() == id).findFirst().orElseThrow(WebError::notFound);
        AdminDao.Credentials c = admin.credentials(id);
        boolean locked = c != null && c.lockedUntil() != null && c.lockedUntil().isAfter(java.time.LocalDateTime.now());
        return Views.map("id", u.id(), "name", u.fullName(), "email", u.email(), "role", u.role().name(),
                "roleLabel", Views.roleLabel(u.role()), "active", u.active(),
                "service", I18n.data(u.serviceName()), "department", I18n.data(u.departmentName()),
                "studentNumber", c == null ? null : c.studentNumber(), "mustChange", c != null && c.mustChange(),
                "locked", locked, "lockedUntil", locked ? c.lockedUntil().format(Views.HM) : null);
    }

    private static Object unlock(User me, int id) throws Exception {
        AdminDao.UserRow u = admin.users().stream().filter(x -> x.id() == id).findFirst().orElseThrow(WebError::notFound);
        admin.unlock(id);
        new AccountEventDao().record(id, AccountEventDao.UNLOCKED, me.id(), null);
        new AuditDao().log(me.id(), "Compte débloqué : " + u.fullName());       // saved in French, like the desktop
        return null;
    }

    private static Object audit(WebRequest r) throws Exception {
        AuditDao audit = new AuditDao();
        String q = r.opt("q") == null ? "" : r.opt("q");
        int page = r.optInteger("page") == null ? 0 : Math.max(0, r.integer("page"));
        List<Map<String, Object>> items = audit.search(q, 25, page * 25).stream().map(e -> Views.map(
                "when", Views.when(e.when()), "user", e.userName(), "action", e.action())).toList();
        return Views.map("items", items, "total", audit.count(q), "page", page);
    }
}
