package web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import model.Role;
import model.User;
import ui.common.I18n;

import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * One call from the phone: the path, the values it sent (in the address or as JSON), and the
 * signed-in account. The helpers refuse missing or wrong values with a message for the user.
 */
final class WebRequest {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int MAX_BODY = 64 * 1024;        // a message is at most a few thousand characters

    final HttpExchange exchange;
    final String method;
    final String path;                                    // without "/api"
    final WebSession session;                             // null when not signed in
    private final Map<String, String> query = new HashMap<>();
    private Map<String, Object> body;

    WebRequest(HttpExchange exchange, WebSession session) {
        this.exchange = exchange;
        this.method = exchange.getRequestMethod();
        this.path = exchange.getRequestURI().getPath().substring("/api".length());
        this.session = session;
        String raw = exchange.getRequestURI().getRawQuery();
        if (raw != null) {
            for (String pair : raw.split("&")) {
                int eq = pair.indexOf('=');
                if (eq <= 0) continue;
                query.put(URLDecoder.decode(pair.substring(0, eq), StandardCharsets.UTF_8),
                          URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8));
            }
        }
    }

    boolean is(String method, String path) {
        return this.method.equals(method) && this.path.equals(path);
    }

    // ---------- who ----------
    /** The signed-in account; a 401 makes the phone show the login page. */
    User user() {
        if (session == null) throw new WebError(401, I18n.t("Votre session a expiré. Reconnectez-vous."));
        if (session.mustChangePassword && !path.equals("/password") && !path.equals("/me") && !path.equals("/logout")) {
            throw new WebError(403, I18n.t("Choisissez d'abord un nouveau mot de passe."));
        }
        return session.user;
    }

    /** The signed-in account, if it has one of these roles. */
    User user(Role... roles) {
        User u = user();
        if (Arrays.stream(roles).noneMatch(r -> r == u.role())) throw WebError.forbidden();
        return u;
    }

    // ---------- values ----------
    @SuppressWarnings("unchecked")
    private Map<String, Object> body() {
        if (body != null) return body;
        body = new HashMap<>();
        if (!method.equals("POST")) return body;
        try (InputStream in = exchange.getRequestBody()) {
            byte[] bytes = in.readNBytes(MAX_BODY + 1);
            if (bytes.length > MAX_BODY) throw WebError.bad(I18n.t("Texte trop long."));
            if (bytes.length > 0) body = JSON.readValue(bytes, Map.class);
        } catch (WebError e) {
            throw e;
        } catch (Exception e) {
            throw WebError.bad(I18n.t("Requête invalide."));
        }
        return body;
    }

    /** A value from the JSON body, else from the address; null when absent. */
    String opt(String key) {
        Object v = body().get(key);
        if (v == null) v = query.get(key);
        if (v == null) return null;
        String s = String.valueOf(v).strip();
        return s.isEmpty() ? null : s;
    }

    String text(String key, int max) {
        String s = opt(key);
        if (s == null) throw WebError.bad(I18n.t("Veuillez remplir tous les champs."));
        if (s.length() > max) throw WebError.bad(I18n.t("Texte trop long."));
        return s;
    }

    /** Free text that may be empty (a reply, a reason). */
    String optText(String key, int max) {
        String s = opt(key);
        if (s != null && s.length() > max) throw WebError.bad(I18n.t("Texte trop long."));
        return s;
    }

    int integer(String key) {
        String s = opt(key);
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            throw WebError.bad(I18n.t("Requête invalide."));
        }
    }

    Integer optInteger(String key) {
        return opt(key) == null ? null : integer(key);
    }

    boolean flag(String key) {
        return "true".equalsIgnoreCase(opt(key));
    }

    LocalDate date(String key) {
        try {
            return LocalDate.parse(opt(key));
        } catch (DateTimeParseException | NullPointerException e) {
            throw WebError.bad(I18n.t("Requête invalide."));
        }
    }

    LocalDate optDate(String key) {
        return opt(key) == null ? null : date(key);
    }

    LocalTime time(String key) {
        try {
            return LocalTime.parse(opt(key));
        } catch (DateTimeParseException | NullPointerException e) {
            throw WebError.bad(I18n.t("Requête invalide."));
        }
    }

    <E extends Enum<E>> E choice(String key, Class<E> type) {
        try {
            return Enum.valueOf(type, opt(key));
        } catch (Exception e) {
            throw WebError.bad(I18n.t("Requête invalide."));
        }
    }

    <E extends Enum<E>> E optChoice(String key, Class<E> type) {
        return opt(key) == null ? null : choice(key, type);
    }
}
