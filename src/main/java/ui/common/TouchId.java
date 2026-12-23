package ui.common;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;

/**
 * Touch ID on this Mac. The fingerprint never leaves the Mac and the application never sees it: macOS shows
 * its own prompt (through the small helper "native/mac/RDV USTO", written in Swift) and only answers "it is
 * the owner" or "it is not". After the finger, the helper gives back this Mac's sign-in token, kept in the
 * user's Keychain; the server checks the token (see dao.TrustedDeviceDao). One account per Mac.
 */
public final class TouchId {

    /** What happened with the fingerprint prompt. */
    public enum Outcome { OK, CANCELLED, UNAVAILABLE, NOT_ENROLLED, LOCKED, ERROR }

    /** A token read after the finger was recognised, or why there is none. */
    public record Read(Outcome outcome, String token) {}

    private static final Preferences PREFS = Preferences.userRoot().node("dz/usto/rdv/touchid");
    private static Boolean available;

    private TouchId() {}

    // ---------- the helper ----------
    /** The helper: next to the installed app's jar, or in the project folder when run from NetBeans. */
    private static Path helper() {
        try {
            Path code = Path.of(TouchId.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            Path dir = Files.isDirectory(code) ? code.getParent().getParent() : code.getParent();   // target/classes -> project; the jar -> its folder
            for (Path p : new Path[]{dir.resolve("touchid/RDV USTO"), dir.resolve("native/mac/bin/RDV USTO"),
                                     Path.of("native/mac/bin/RDV USTO")}) {
                if (Files.isExecutable(p)) return p;
            }
        } catch (Exception ignored) { }
        return null;
    }

    private record Run(int code, String out) {}

    /** Starts the helper; {@code input} goes to its standard input. Waits at most {@code seconds}. */
    private static Run run(String input, long seconds, String... args) throws IOException, InterruptedException {
        Path h = helper();
        if (h == null) return new Run(2, "");
        String[] cmd = new String[args.length + 1];
        cmd[0] = h.toString();
        System.arraycopy(args, 0, cmd, 1, args.length);
        Process p = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.DISCARD).start();
        try (OutputStream in = p.getOutputStream()) {
            if (input != null) in.write(input.getBytes(StandardCharsets.UTF_8));
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream s = p.getInputStream()) {
            s.transferTo(out);
        }
        if (!p.waitFor(seconds, TimeUnit.SECONDS)) {
            p.destroyForcibly();
            return new Run(1, "");
        }
        return new Run(p.exitValue(), out.toString(StandardCharsets.UTF_8).trim());
    }

    private static Outcome outcome(int code) {
        return switch (code) {
            case 0 -> Outcome.OK;
            case 1 -> Outcome.CANCELLED;
            case 2 -> Outcome.UNAVAILABLE;
            case 3 -> Outcome.NOT_ENROLLED;
            case 4 -> Outcome.LOCKED;
            default -> Outcome.ERROR;
        };
    }

    // ---------- what the screens use ----------
    /** A Mac with a Touch ID sensor and a finger recorded in System Settings (asked once, then remembered). */
    public static synchronized boolean available() {
        if (available == null) {
            boolean mac = System.getProperty("os.name", "").toLowerCase().contains("mac");
            try {
                available = mac && run(null, 5, "available").code() == 0;
            } catch (Exception e) {
                available = false;
            }
        }
        return available;
    }

    /** The name macOS gives this Mac (e.g. "MacBook Air de Said"), remembered when Touch ID is turned on. */
    public static String deviceName() {
        String saved = PREFS.get("device", null);
        if (saved != null) return saved;
        try {
            Process p = new ProcessBuilder("scutil", "--get", "ComputerName").redirectErrorStream(true).start();
            String name = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
            if (p.waitFor(3, TimeUnit.SECONDS) && p.exitValue() == 0 && !name.isBlank())
                return name.length() > 120 ? name.substring(0, 120) : name;
        } catch (Exception ignored) { }
        return "Mac";
    }

    /** The account that signs in with Touch ID on this Mac, or null. */
    public static String email() { return PREFS.get("email", null); }

    /** That account's first name, for the button "Continuer en tant que …". */
    public static String firstName() { return PREFS.get("name", ""); }

    /** Is Touch ID on, on this Mac, for this account? */
    public static boolean onFor(String email) { return email != null && email.equalsIgnoreCase(email()); }

    /** The person said "Plus tard" once: do not ask again after each sign-in. */
    public static boolean declined(String email) { return PREFS.getBoolean("declined." + email.toLowerCase(), false); }

    public static void setDeclined(String email) { PREFS.putBoolean("declined." + email.toLowerCase(), true); }

    /** Only the fingerprint prompt ({@code reason} completes macOS's sentence "RDV USTO essaie de …"). Blocks: call off the EDT. */
    public static Outcome confirm(String reason) {
        try {
            return outcome(run(null, 120, "auth", reason).code());
        } catch (Exception e) {
            return Outcome.ERROR;
        }
    }

    /** Keeps the token in the Keychain and remembers the account. Blocks: call off the EDT. */
    public static boolean remember(int userId, String email, String fullName, String token) {
        try {
            if (run(token, 10, "store", String.valueOf(userId)).code() != 0) return false;
        } catch (Exception e) {
            return false;
        }
        PREFS.put("device", deviceName());
        PREFS.put("email", email);
        PREFS.putInt("user", userId);
        PREFS.put("name", fullName == null ? "" : fullName.trim().split("\\s+")[0]);
        PREFS.remove("declined." + email.toLowerCase());
        return true;
    }

    /** The fingerprint prompt, then this Mac's token. Blocks: call off the EDT. */
    public static Read signIn(String reason) {
        int user = PREFS.getInt("user", -1);
        if (user < 0) return new Read(Outcome.NOT_ENROLLED, null);
        try {
            Run r = run(null, 120, "read", String.valueOf(user), reason);
            return new Read(outcome(r.code()), r.code() == 0 ? r.out() : null);
        } catch (Exception e) {
            return new Read(Outcome.ERROR, null);
        }
    }

    /** Forgets the token and the account on this Mac. Blocks briefly: call off the EDT. */
    public static void forget() {
        int user = PREFS.getInt("user", -1);
        if (user >= 0) {
            try {
                run(null, 10, "delete", String.valueOf(user));
            } catch (Exception ignored) { }
        }
        PREFS.remove("email");
        PREFS.remove("user");
        PREFS.remove("name");
    }

    // ---------- turning it on and off (the login offer and the "Sécurité" section) ----------
    /**
     * Turns Touch ID on for this person on this Mac: the finger first (so only the Mac's owner can do it),
     * then a new token from the server, kept in the Keychain. Blocks: call off the EDT.
     */
    public static Outcome enable(model.User user) throws java.sql.SQLException {
        Outcome finger = confirm(I18n.t("activer la connexion par Touch ID"));
        if (finger != Outcome.OK) return finger;
        dao.TrustedDeviceDao devices = new dao.TrustedDeviceDao();
        String device = deviceName();
        String previous = email();
        if (previous != null && !previous.equalsIgnoreCase(user.email())) forget();   // one account per Mac
        String token = devices.enroll(user.id(), device);
        if (!remember(user.id(), user.email(), user.fullName(), token)) {
            devices.revoke(user.id(), device);
            return Outcome.ERROR;
        }
        return Outcome.OK;
    }

    /** Turns Touch ID off for this person on this Mac (server and Keychain). Blocks: call off the EDT. */
    public static void disable(model.User user) throws java.sql.SQLException {
        new dao.TrustedDeviceDao().revoke(user.id(), deviceName());
        if (onFor(user.email())) forget();
    }

    /** Is it on for this person here? Both sides must agree: the Keychain token and the server. Blocks. */
    public static boolean isOn(model.User user) throws java.sql.SQLException {
        return onFor(user.email()) && new dao.TrustedDeviceDao().isEnrolled(user.id(), deviceName());
    }

    /** The message to show for a failed prompt, or null when there is nothing to say (cancelled). */
    public static String message(Outcome o) {
        return switch (o) {
            case OK, CANCELLED -> null;
            case LOCKED -> I18n.t("Touch ID est bloqué après trop d'essais. Déverrouillez le Mac avec son mot de passe, puis réessayez.");
            case UNAVAILABLE -> I18n.t("Touch ID n'est pas disponible : ajoutez une empreinte dans Réglages Système › Touch ID et mot de passe.");
            case NOT_ENROLLED -> I18n.t("Touch ID n'est plus actif sur ce Mac. Connectez-vous avec votre mot de passe.");
            case ERROR -> I18n.t("Touch ID n'a pas pu être utilisé. Connectez-vous avec votre mot de passe.");
        };
    }

}
