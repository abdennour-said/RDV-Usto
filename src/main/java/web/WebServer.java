package web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import ui.common.I18n;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

/**
 * The phone version of RDV USTO: a small web server that runs on the Mac, next to the desktop app, and
 * uses the same database classes (dao, model). A phone on the same Wi-Fi opens http://&lt;Mac's address&gt;:8765
 * in its browser.
 *
 * <p>Pages are files in resources/web (HTML, CSS, JavaScript); the phone asks the server for data at
 * /api/... and receives JSON. The server answers one request at a time (each is a short database call),
 * so the interface language can be set for each request ({@link I18n#setForWeb}) without two phones mixing
 * their languages. It runs in its own process: {@code RdvUsto --web}, started by the desktop app.
 */
public final class WebServer {
    public static final int PORT = 8765;

    /** The port to listen on: the one an online host gives (variable PORT, e.g. Render), else 8765. */
    static int port() {
        try {
            String p = System.getenv("PORT");
            return p == null || p.isBlank() ? PORT : Integer.parseInt(p.strip());
        } catch (NumberFormatException e) {
            return PORT;
        }
    }

    /**
     * True when the phone reached us through HTTPS. Online, the host decrypts HTTPS in front of us and says
     * so in the header X-Forwarded-Proto; then the login cookie is marked "Secure" (never sent unencrypted).
     */
    static boolean https(HttpExchange ex) {
        Headers h = ex.getRequestHeaders();
        if ("https".equalsIgnoreCase(h.getFirst("X-Forwarded-Proto"))) return true;   // an online host (Render...)
        if (h.getFirst("Tailscale-Funnel-Request") != null) return true;              // the Tailscale tunnel
        String host = h.getFirst("Host");                     // the tunnel's fixed address (phone.url = https://...)
        return host != null && PUBLIC_HOST != null && host.equalsIgnoreCase(PUBLIC_HOST);
    }

    /** The host name of the fixed https address (phone.url in db.properties), or null. */
    private static final String PUBLIC_HOST = publicHost();

    private static String publicHost() {
        String url = dao.Db.setting("phone.url");
        if (url == null || !url.startsWith("https://")) return null;
        try {
            return java.net.URI.create(url).getHost();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
    static final ObjectMapper JSON = new ObjectMapper();
    private static final dao.UserDao USERS = new dao.UserDao();
    /** Returned by a role's handler when the path is not one of its own. */
    static final Object NOT_MINE = new Object();

    /** A picture (or other file) as an answer instead of JSON; {@code maxAge}: seconds the phone may keep it. */
    record Binary(String type, byte[] body, int maxAge) {}

    private WebServer() {}

    public static void main(String[] args) throws IOException {
        System.setProperty("java.awt.headless", "true");     // no window in this process
        I18n.setForWeb(I18n.Language.FR);
        I18n.reloadDataTexts();                              // services' and departments' names in AR / EN
        ui.common.Brand.reload();                            // the university's name and logo (login page, icons)
        if (java.util.Arrays.asList(args).contains("--child")) {
            // started by the desktop app: when it quits, its end of our input closes and we stop too
            Thread watch = new Thread(() -> {
                try { while (System.in.read() >= 0) { /* nothing to read */ } } catch (IOException ignored) { }
                System.exit(0);
            }, "parent-watch");
            watch.setDaemon(true);
            watch.start();
        }
        try {
            start(port());
        } catch (java.net.BindException e) {
            System.out.println("PORT-BUSY");                 // already running (another window): the desktop app reads this
            System.exit(2);
        }
        System.out.println("READY");
        System.out.println("RDV USTO, phone version: open one of these addresses on a phone connected to the same Wi-Fi:");
        for (String a : addresses()) System.out.println("  " + a);
    }

    public static HttpServer start(int port) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        java.util.concurrent.ExecutorService thread = Executors.newSingleThreadExecutor();
        server.setExecutor(thread);                                // one request at a time (see the class comment)
        server.createContext("/", WebServer::handle);
        server.start();
        PushApi.startReminders(thread);                            // phone reminders 2 hours before, checked every minute
        return server;
    }

    /** http://192.168.1.12:8765 ... : the Mac's addresses on the local network. */
    public static List<String> addresses() {
        List<String> out = new ArrayList<>();
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || n.isVirtual()) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (a instanceof Inet4Address && a.isSiteLocalAddress()) out.add("http://" + a.getHostAddress() + ":" + PORT);
                }
            }
        } catch (Exception ignored) {
            // no network: nothing to show
        }
        return out;
    }

    // =====================================================================
    // Every request
    // =====================================================================
    private static void handle(HttpExchange ex) throws IOException {
        try {
            securityHeaders(ex.getResponseHeaders());
            if (https(ex)) ex.getResponseHeaders().set("Strict-Transport-Security", "max-age=31536000");   // always HTTPS from now on
            String path = ex.getRequestURI().getPath();
            if (path.startsWith("/api/")) api(ex);
            else file(ex, path);
        } catch (Exception e) {
            e.printStackTrace();
            try {
                send(ex, 500, "application/json", error(I18n.t("Erreur du serveur.")));
            } catch (Exception ignored) {
                // the phone has gone
            }
        } finally {
            ex.close();
        }
    }

    /** The browser may only load this site's own files, never show it in a frame, never guess file types. */
    private static void securityHeaders(Headers h) {
        h.set("X-Content-Type-Options", "nosniff");
        h.set("X-Frame-Options", "DENY");
        h.set("Referrer-Policy", "no-referrer");
        h.set("Content-Security-Policy", "default-src 'self'; img-src 'self' data:; style-src 'self'; script-src 'self'; "
                + "connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'self'");
    }

    // =====================================================================
    // /api/...: data as JSON
    // =====================================================================
    private static void api(HttpExchange ex) throws IOException {
        // the interface language of the phone that asks (sent with every request)
        I18n.setForWeb(I18n.Language.parse(ex.getRequestHeaders().getFirst("X-Lang")));
        Headers out = ex.getResponseHeaders();
        out.set("Cache-Control", "no-store");
        WebSession session = WebSession.find(cookie(ex, "rdv"));
        // a disabled account, a new role or a changed password signs this phone out at once
        if (session != null && !session.stillValid(USERS)) session = null;
        // a change must come from this site's own page: other sites cannot add this header
        if (ex.getRequestMethod().equals("POST") && !"1".equals(ex.getRequestHeaders().getFirst("X-RDV"))) {
            send(ex, 403, "application/json", error(I18n.t("Accès refusé.")));
            return;
        }
        if (!ex.getRequestMethod().equals("GET") && !ex.getRequestMethod().equals("POST")) {
            send(ex, 405, "application/json", error(I18n.t("Requête invalide.")));
            return;
        }
        WebRequest r = new WebRequest(ex, session);
        try {
            Object result = ExtrasApi.handle(r);
            if (result == NOT_MINE) result = MoreApi.handle(r);
            if (result == NOT_MINE) result = PasskeyApi.handle(r);
            if (result == NOT_MINE) result = PushApi.handle(r);
            if (result == NOT_MINE) result = AssistantApi.handle(r);
            if (result == NOT_MINE) result = AccountApi.handle(r);
            if (result == NOT_MINE) result = StudentApi.handle(r);
            if (result == NOT_MINE) result = ManagerApi.handle(r);
            if (result == NOT_MINE) result = AdminApi.handle(r);
            if (result == NOT_MINE) result = SupportApi.handle(r);
            if (result == NOT_MINE) throw WebError.notFound();
            if (result instanceof Binary b) {
                out.set("Cache-Control", b.maxAge() > 0 ? "public, max-age=" + b.maxAge() : "private, no-store");
                send(ex, 200, b.type(), b.body());
                return;
            }
            send(ex, 200, "application/json", JSON.writeValueAsBytes(result == null ? Map.of("ok", true) : result));
        } catch (WebError e) {
            send(ex, e.status, "application/json", error(e.getMessage()));
        } catch (dao.BookingRuleException e) {
            send(ex, 400, "application/json", error(e.getMessage()));    // a service's rule, already worded for the user
        } catch (java.sql.SQLException e) {
            e.printStackTrace();
            send(ex, 503, "application/json", error(I18n.t("Connexion à la base de données impossible.")));
        } catch (Exception e) {
            e.printStackTrace();
            send(ex, 500, "application/json", error(I18n.t("Erreur du serveur.")));
        }
    }

    static String cookie(HttpExchange ex, String name) {
        List<String> all = ex.getRequestHeaders().get("Cookie");
        if (all == null) return null;
        for (String line : all) {
            for (String part : line.split(";")) {
                String p = part.strip();
                if (p.startsWith(name + "=")) return p.substring(name.length() + 1);
            }
        }
        return null;
    }

    private static byte[] error(String message) throws IOException {
        return JSON.writeValueAsBytes(Map.of("error", message == null ? "" : message));
    }

    static void send(HttpExchange ex, int status, String type, byte[] body) throws IOException {
        ex.getResponseHeaders().set("Content-Type", type + (type.startsWith("text/") || type.endsWith("json") ? "; charset=utf-8" : ""));
        ex.sendResponseHeaders(status, body.length);
        try (OutputStream o = ex.getResponseBody()) {
            o.write(body);
        }
    }

    // =====================================================================
    // The page's files (resources/web) and the app's fonts (resources/fonts)
    // =====================================================================
    private static void file(HttpExchange ex, String path) throws IOException {
        if (!ex.getRequestMethod().equals("GET") && !ex.getRequestMethod().equals("HEAD")) {
            send(ex, 405, "text/plain", new byte[0]);
            return;
        }
        if (path.contains("..") || path.contains("\\")) {
            send(ex, 404, "text/plain", "Not found".getBytes(StandardCharsets.UTF_8));
            return;
        }
        byte[] icon = switch (path) {                         // home-screen icons: the university's logo
            case "/icon-180.png" -> ExtrasApi.iconPng(180, 0.10);
            case "/icon-192.png" -> ExtrasApi.iconPng(192, 0.10);
            case "/icon-512.png" -> ExtrasApi.iconPng(512, 0.10);
            case "/icon-maskable-512.png" -> ExtrasApi.iconPng(512, 0.20);
            default -> null;
        };
        if (icon != null && icon.length > 0) {
            ex.getResponseHeaders().set("Cache-Control", "no-cache");
            send(ex, 200, "image/png", icon);
            return;
        }
        String resource = path.startsWith("/fonts/") ? path
                : "/web" + (path.equals("/") || !path.contains(".") ? "/index.html" : path);   // the app's own pages: index.html
        try (InputStream in = WebServer.class.getResourceAsStream(resource)) {
            if (in == null) {
                send(ex, 404, "text/plain", "Not found".getBytes(StandardCharsets.UTF_8));
                return;
            }
            byte[] bytes = in.readAllBytes();
            Headers h = ex.getResponseHeaders();
            h.set("Cache-Control", resource.startsWith("/fonts/") ? "max-age=604800" : "no-cache");
            // the phone keeps the file and only asks "has it changed?" (304: nothing to download again)
            String etag = "\"" + Integer.toHexString(java.util.Arrays.hashCode(bytes)) + "-" + bytes.length + "\"";
            h.set("ETag", etag);
            if (etag.equals(ex.getRequestHeaders().getFirst("If-None-Match"))) {
                ex.sendResponseHeaders(304, -1);
                ex.close();
                return;
            }
            String type = type(resource);
            String accept = ex.getRequestHeaders().getFirst("Accept-Encoding");
            if (accept != null && accept.contains("gzip") && bytes.length > 1024
                    && (type.startsWith("text/") || type.contains("javascript") || type.contains("json") || type.contains("svg"))) {
                java.io.ByteArrayOutputStream z = new java.io.ByteArrayOutputStream();
                try (java.util.zip.GZIPOutputStream g = new java.util.zip.GZIPOutputStream(z)) { g.write(bytes); }
                h.set("Content-Encoding", "gzip");
                h.set("Vary", "Accept-Encoding");
                bytes = z.toByteArray();
            }
            send(ex, 200, type, bytes);
        }
    }

    private static String type(String name) {
        String n = name.toLowerCase();
        if (n.endsWith(".html")) return "text/html";
        if (n.endsWith(".css")) return "text/css";
        if (n.endsWith(".js")) return "text/javascript";
        if (n.endsWith(".json") || n.endsWith(".webmanifest")) return "application/json";
        if (n.endsWith(".svg")) return "image/svg+xml";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".ttf")) return "font/ttf";
        return "application/octet-stream";
    }
}
