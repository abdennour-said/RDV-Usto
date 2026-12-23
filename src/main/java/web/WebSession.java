package web;

import model.User;
import ui.common.I18n;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who is signed in on which phone. After login the phone receives a long random token in a cookie
 * the page's scripts cannot read (HttpOnly); each request brings it back. Nothing is written to disk:
 * stopping the server signs every phone out. A session unused for 8 hours ends.
 */
final class WebSession {
    private static final long IDLE_MS = 8 * 60 * 60 * 1000L;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Map<String, WebSession> ALL = new ConcurrentHashMap<>();

    final String token;
    final User user;
    I18n.Language language;
    boolean mustChangePassword;          // a temporary password: only the "new password" page until it is changed
    Integer chosenService;               // a department manager: the service they work on
    volatile Object assistant;           // the Maw3idi conversation of this phone (AssistantApi.Run)
    String stamp;                        // the account's role + password fingerprint when signed in (UserDao.accountStamp)
    private long lastSeen = System.currentTimeMillis();

    private WebSession(String token, User user, I18n.Language language) {
        this.token = token;
        this.user = user;
        this.language = language;
    }

    static WebSession open(User user, I18n.Language language) {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        WebSession s = new WebSession(token, user, language);
        ALL.put(token, s);
        return s;
    }

    /** The session of this token, or null (unknown, or unused for too long). */
    static WebSession find(String token) {
        if (token == null) return null;
        WebSession s = ALL.get(token);
        if (s == null) return null;
        long now = System.currentTimeMillis();
        if (now - s.lastSeen > IDLE_MS) {
            ALL.remove(token);
            return null;
        }
        s.lastSeen = now;
        return s;
    }

    static void close(String token) {
        if (token != null) ALL.remove(token);
    }

    /**
     * Still the same account as at sign-in? Signs the phone out when the account was disabled, its role
     * changed, or its password was changed anywhere (another phone, the desktop app, an administrator).
     * If the database cannot be reached, the phone stays signed in (the request itself will report it).
     */
    boolean stillValid(dao.UserDao users) {
        try {
            String now = users.accountStamp(user.id());
            if (now == null || (stamp != null && !stamp.equals(now)) || !now.startsWith(user.role().name() + ":")) {
                ALL.remove(token);
                return false;
            }
            return true;
        } catch (java.sql.SQLException e) {
            return true;
        }
    }

    /** After a password change: every other phone of this account is signed out. */
    static void closeOthers(int userId, String keepToken) {
        ALL.values().removeIf(s -> s.user.id() == userId && !s.token.equals(keepToken));
    }

    /** The cookie that carries the token: only for this site, not readable by scripts, sent only by its own pages. */
    String cookie(boolean https) {
        return "rdv=" + token + "; Path=/; HttpOnly; SameSite=Strict; Max-Age=" + (IDLE_MS / 1000) + (https ? "; Secure" : "");
    }

    static String expiredCookie(boolean https) {
        return "rdv=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0" + (https ? "; Secure" : "");
    }
}
