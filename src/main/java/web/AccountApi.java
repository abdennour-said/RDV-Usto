package web;

import dao.AccountEventDao;
import dao.NotificationDao;
import dao.PlatformDao;
import dao.UserDao;
import model.PlatformSettings;
import model.Role;
import model.User;
import ui.common.I18n;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * For every role: the translations, signing in and out, "who am I", the language, the password, and
 * the notifications. Signing in follows the same rules as the desktop login window: a locked account
 * waits, too many wrong passwords lock it, during maintenance only administrators get in.
 */
final class AccountApi {
    private static final UserDao users = new UserDao();
    private static final NotificationDao notifications = new NotificationDao();

    private AccountApi() {}

    static Object handle(WebRequest r) throws Exception {
        if (r.is("GET", "/i18n")) return i18n(r);
        if (r.is("POST", "/login")) return login(r);
        if (r.is("POST", "/logout")) return logout(r);
        if (r.is("GET", "/me")) return me(r);
        if (r.is("POST", "/lang")) return language(r);
        if (r.is("POST", "/password")) return password(r);
        if (r.is("GET", "/notifications")) return notifications(r);
        if (r.is("POST", "/notifications/read")) return markRead(r);
        return WebServer.NOT_MINE;
    }

    /** The whole language file: the page translates its own labels with it. */
    private static Object i18n(WebRequest r) {
        I18n.Language l = I18n.Language.parse(r.opt("lang"));
        return Views.map("lang", l.code, "rtl", l.rtl(), "table", I18n.table(l));
    }

    private static Object login(WebRequest r) throws Exception {
        String id = r.text("id", 120);
        String password = r.text("password", 200);
        PlatformSettings ps = new PlatformDao().settingsOrDefaults();
        String account = users.loginEmail(id);                    // a student's matricule -> their e-mail
        AccountEventDao events = new AccountEventDao();           // for the support team's activity timeline
        int locked = users.lockedMinutes(account);
        if (locked > 0) {
            events.recordByEmail(account, AccountEventDao.LOGIN_BLOCKED);
            throw WebError.bad(I18n.f("Trop de mots de passe erronés : ce compte est bloqué pendant encore {0} min.", locked));
        }
        Optional<User> found = users.authenticate(id, password);
        if (found.isEmpty()) {
            events.recordByEmail(account, AccountEventDao.LOGIN_FAILED);
            if (users.recordFailedLogin(account, ps.maxFailedLogins(), ps.lockoutMinutes())) {
                events.recordByEmail(account, AccountEventDao.LOCKED);
                throw WebError.bad(I18n.f("Trop de mots de passe erronés : ce compte est bloqué pendant {0} min.", ps.lockoutMinutes()));
            }
            throw WebError.bad(I18n.t("Identifiant ou mot de passe incorrect."));
        }
        User user = found.get();
        users.clearFailedLogins(user.id());
        return startSession(r, user, ps, I18n.t("Téléphone"));
    }

    /** The account is known (password or Face ID): opens the phone's session, like the desktop does. */
    static Object startSession(WebRequest r, User user, PlatformSettings ps, String how) throws Exception {
        if (ps.maintenance() && user.role() != Role.ADMIN) {
            throw WebError.bad(I18n.t("La plateforme est en maintenance : seuls les administrateurs peuvent se connecter pour le moment."));
        }
        new AccountEventDao().record(user.id(), AccountEventDao.LOGIN, null, how);
        // the language: the one chosen on the phone's login page, else the one saved for this account
        String saved = users.language(user.id());
        I18n.Language lang = r.opt("lang") != null ? I18n.Language.parse(r.opt("lang")) : I18n.Language.parse(saved);
        WebSession s = WebSession.open(user, lang);
        s.mustChangePassword = users.mustChangePassword(user.id());
        s.stamp = users.accountStamp(user.id());                  // checked again on every request (WebSession.stillValid)
        r.exchange.getResponseHeaders().add("Set-Cookie", s.cookie(WebServer.https(r.exchange)));
        I18n.setForWeb(lang);
        return describe(s);
    }

    private static Object logout(WebRequest r) {
        if (r.session != null) WebSession.close(r.session.token);
        r.exchange.getResponseHeaders().add("Set-Cookie", WebSession.expiredCookie(WebServer.https(r.exchange)));
        return null;
    }

    private static Object me(WebRequest r) throws Exception {
        r.user();
        return describe(r.session);
    }

    /** The account, its language and colours, and the number of unread notifications. */
    private static Map<String, Object> describe(WebSession s) throws Exception {
        String[] look = users.appearance(s.user.id());
        return Views.map("user", Views.user(s.user), "lang", s.language.code, "mustChangePassword", s.mustChangePassword,
                "mode", look[0] == null ? "LIGHT" : look[0], "accent", look[1] == null ? "BLEU" : look[1],
                "unread", notifications.unreadCount(s.user.id()));
    }

    /** Saved for the account: the desktop app opens in it too. */
    private static Object language(WebRequest r) throws Exception {
        User u = r.user();
        I18n.Language l = I18n.Language.parse(r.text("lang", 2));
        r.session.language = l;
        users.saveLanguage(u.id(), l.code);
        return null;
    }

    /** A temporary password is replaced without the old one; otherwise the current one is checked. */
    private static Object password(WebRequest r) throws Exception {
        User u = r.user();
        String fresh = r.text("new", 200);
        if (fresh.length() < 8 || !fresh.matches(".*[A-Za-z].*") || !fresh.matches(".*\\d.*")) {
            throw WebError.bad(I18n.t("Le mot de passe doit contenir au moins 8 caractères, dont une lettre et un chiffre."));
        }
        if (r.session.mustChangePassword) {
            users.setOwnPassword(u.id(), fresh);
            r.session.mustChangePassword = false;
        } else if (!users.changePassword(u.id(), r.text("current", 200), fresh)) {
            throw WebError.bad(I18n.t("Mot de passe actuel incorrect."));
        }
        r.session.stamp = users.accountStamp(u.id());            // this phone stays signed in...
        WebSession.closeOthers(u.id(), r.session.token);         // ...every other phone of the account is signed out
        return null;
    }

    private static Object notifications(WebRequest r) throws Exception {
        User u = r.user();
        List<Map<String, Object>> list = notifications.list(u.id(), false, 60).stream().map(Views::notification).toList();
        return Views.map("items", list, "unread", notifications.unreadCount(u.id()));
    }

    private static Object markRead(WebRequest r) throws Exception {
        User u = r.user();
        Integer id = r.optInteger("id");
        if (id == null) notifications.markAllRead(u.id());
        else notifications.markRead(id, u.id());
        return Views.map("unread", notifications.unreadCount(u.id()));
    }
}
