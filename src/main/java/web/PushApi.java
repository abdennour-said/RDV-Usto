package web;

import dao.Db;
import dao.NotificationDao;
import dao.PushDao;
import dao.UserDao;
import model.Role;
import model.User;
import ui.common.I18n;
import ui.common.NotificationText;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static web.Views.map;

/**
 * Reminders on the phone 2 hours before an appointment (Web Push). The student turns them on for one
 * phone ("Activer les rappels"); the phone server then checks every minute which appointments start
 * within 2 hours and sends each one reminder, in the student's language, to the student's phones.
 * <ul>
 *   <li>GET  /push/key: the server's public key, needed by the phone to subscribe;</li>
 *   <li>GET  /push/status?endpoint=: whether reminders are on for this phone;</li>
 *   <li>POST /push/subscribe {endpoint, p256dh, auth} and /push/unsubscribe {endpoint}.</li>
 * </ul>
 */
final class PushApi {
    private PushApi() {}

    private static final PushDao dao = new PushDao();
    private static final UserDao users = new UserDao();
    private static final NotificationDao notifications = new NotificationDao();
    private static boolean missingTableReported;

    static Object handle(WebRequest r) throws Exception {
        if (!r.path.startsWith("/push/")) return WebServer.NOT_MINE;
        if (r.is("GET", "/push/key")) {
            r.user(Role.STUDENT);
            return map("key", WebPush.publicKey());
        }
        if (r.is("GET", "/push/status")) {
            User me = r.user(Role.STUDENT);
            String endpoint = r.opt("endpoint");
            return map("on", endpoint != null && dao.has(me.id(), endpoint));
        }
        if (r.is("POST", "/push/subscribe")) {
            User me = r.user(Role.STUDENT);
            String endpoint = r.text("endpoint", 600);
            String p256dh = r.text("p256dh", 200);
            String auth = r.text("auth", 60);
            if (!WebPush.allowedEndpoint(endpoint)) throw WebError.bad(I18n.t("Requête invalide."));
            try {
                WebPush.publicKey(java.util.Base64.getUrlDecoder().decode(p256dh));   // a real P-256 key, else refused
                if (java.util.Base64.getUrlDecoder().decode(auth).length != 16) throw new IllegalArgumentException();
            } catch (Exception e) {
                throw WebError.bad(I18n.t("Requête invalide."));
            }
            dao.save(me.id(), endpoint, p256dh, auth);
            return map("on", true);
        }
        if (r.is("POST", "/push/unsubscribe")) {
            User me = r.user(Role.STUDENT);
            dao.remove(me.id(), r.text("endpoint", 600));
            return map("on", false);
        }
        return WebServer.NOT_MINE;
    }

    // =====================================================================
    // every minute
    // =====================================================================

    /**
     * Starts the check. It runs on {@code serverThread}, the same single thread as the requests, so the
     * language set for one message never mixes with a request being answered.
     */
    static void startReminders(ExecutorService serverThread) {
        var clock = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "push-reminders");
            t.setDaemon(true);
            return t;
        });
        clock.scheduleWithFixedDelay(() -> {
            try {
                serverThread.submit(PushApi::sendDue);
            } catch (Exception ignored) {
                // the server is stopping
            }
        }, 20, 60, TimeUnit.SECONDS);
    }

    private static void sendDue() {
        List<NotificationDao.Reminder> due;
        try {
            due = notifications.sendTwoHourReminders();       // also written in the app's notifications
            missingTableReported = false;
        } catch (java.sql.SQLException e) {
            if (!missingTableReported) System.err.println("Phone reminders off (run database/push.sql): " + e.getMessage());
            missingTableReported = true;
            return;
        }
        String contact = Db.setting("phone.url");
        if (contact == null || !contact.startsWith("https://")) contact = "mailto:rdv-usto@localhost";
        for (NotificationDao.Reminder rem : due) {
            try {
                List<PushDao.Subscription> phones = dao.forUser(rem.studentId());
                if (phones.isEmpty()) continue;
                I18n.setForWeb(I18n.Language.parse(users.language(rem.studentId())));
                String json = WebServer.JSON.writeValueAsString(Map.of(
                        "title", I18n.t("Rappel de rendez-vous"),
                        "body", NotificationText.translate(rem.text()),
                        "url", "/#/appointments",
                        "tag", "rdv-" + rem.appointmentId()));
                for (PushDao.Subscription p : phones) {
                    WebPush.Result res = WebPush.send(p.endpoint(), p.p256dh(), p.auth(), json, 2 * 3600, contact);
                    if (res == WebPush.Result.GONE) dao.forget(p.endpoint());
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
    }
}
