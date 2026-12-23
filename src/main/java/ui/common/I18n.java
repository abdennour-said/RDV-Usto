package ui.common;

import java.awt.ComponentOrientation;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.prefs.Preferences;

/**
 * Languages of the interface: Français (the texts written in the code), English and العربية.
 *
 * How it works: every text shown on screen goes through {@link #t}, with the French sentence as its key.
 * In French it is returned as is; in English or Arabic it is looked up in
 * {@code src/main/resources/i18n/en.txt} or {@code ar.txt} (one line per text: French, a TAB, the
 * translation). A text missing from the file stays in French, so nothing ever disappears.
 *
 * Changing the language rebuilds the open window (see {@link #setReloader}), so every screen is drawn
 * again in the new language. Arabic also turns the layout right-to-left ({@link #orientation()}).
 */
public final class I18n {
    private I18n() {}

    public enum Language {
        FR("fr", "Français", Locale.FRENCH),
        EN("en", "English", Locale.ENGLISH),
        AR("ar", "العربية", Locale.forLanguageTag("ar-DZ"));

        public final String code;
        public final String nativeName;
        public final Locale locale;

        Language(String code, String nativeName, Locale locale) {
            this.code = code;
            this.nativeName = nativeName;
            this.locale = locale;
        }

        public boolean rtl() { return this == AR; }

        /** "fr", "en" or "ar" (as stored in the database); anything else gives French. */
        public static Language parse(String code) {
            for (Language l : values()) if (l.code.equalsIgnoreCase(code == null ? "" : code.trim())) return l;
            return FR;
        }
    }

    private static Language current = Language.FR;
    private static Map<String, String> table = Map.of();
    private static final Set<String> reportedMissing = new HashSet<>();
    private static Runnable reloader;
    private static java.util.function.Consumer<Language> persister;
    private static boolean chosenBeforeLogin;
    private static boolean rtlWatcherInstalled;

    // =====================================================================
    // Current language
    // =====================================================================
    public static Language language() { return current; }
    public static boolean rtl() { return current.rtl(); }

    /**
     * Text typed in French or English (a service's description) shown in the Arabic interface: a final
     * "." or ")" would jump to the start of the line. An invisible left-to-right mark keeps it at the end.
     */
    /**
     * A text that comes from the database (a service's name, description or place, a department, a
     * faculty), typed in French: its translation when the language files have one, else the text as it is.
     * Only for showing: what is saved stays in French.
     */
    public static String data(String text) {
        if (text == null) return null;
        String[] typed = dataTexts.get(text.strip());       // what the administrator typed for this language
        String mine = typed == null ? null : current == Language.AR ? typed[0] : current == Language.EN ? typed[1] : null;
        if (mine != null) return latinInRtl(mine);
        if (current == Language.FR) return text;
        String fromFiles = table.get(text.strip());          // else the language files (no "missing" warning:
        return latinInRtl(fromFiles != null ? fromFiles : text);   // most typed texts have no line there)
    }

    /** French text -> {Arabic, English}, from the services' and departments' translation columns. */
    private static volatile java.util.Map<String, String[]> dataTexts = java.util.Map.of();

    /**
     * Reads the translations the administrator typed (services, departments). Call it off the event
     * thread: at login, and after the administrator saves a service or a department. A database
     * without the translation columns (translations.sql not run) keeps the language files only.
     */
    public static void reloadDataTexts() {
        try {
            dataTexts = new dao.TranslationDao().all();
        } catch (Exception ex) {
            System.err.println("Translations of services not loaded: " + ex.getMessage());
        }
    }

    public static String latinInRtl(String text) {
        if (text == null || !rtl() || text.codePoints().anyMatch(c -> Character.UnicodeBlock.of(c) == Character.UnicodeBlock.ARABIC)) return text;
        return "\u200E" + text + "\u200E";
    }
    public static Locale locale() { return current.locale; }

    public static ComponentOrientation orientation() {
        return rtl() ? ComponentOrientation.RIGHT_TO_LEFT : ComponentOrientation.LEFT_TO_RIGHT;
    }

    /** Sets the language without redrawing anything (used at start-up and right after login). */
    public static void set(Language l) {
        if (l == null) l = Language.FR;
        current = l;
        table = l == Language.FR ? Map.of() : load(l.code);
        Locale.setDefault(Locale.Category.FORMAT, l.locale);
        javax.swing.JComponent.setDefaultLocale(l.locale);
        Theme.applyFonts(l.rtl());                      // Tajawal for Arabic, Geist otherwise
        Dialogs.apply();
        model.Text.setTranslator(I18n::t);
        installRtlWatcher();
    }

    // ---------- phone version (web server, its own process: one request at a time) ----------
    private static final java.util.Map<String, Map<String, String>> tables = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The phone version's server: the language of the request being answered. Nothing of Swing is
     * touched (no window in that process); the language files are read once and kept.
     */
    public static void setForWeb(Language l) {
        if (l == null) l = Language.FR;
        current = l;
        table = l == Language.FR ? Map.of() : tables.computeIfAbsent(l.code, I18n::load);
        model.Text.setTranslator(I18n::t);
    }

    /** French -> translation, the whole language file (sent once to the phone, which translates its own labels). */
    public static Map<String, String> table(Language l) {
        return l == Language.FR ? Map.of() : tables.computeIfAbsent(l.code, I18n::load);
    }

    /** The open window registers how to rebuild itself in a new language (null when nothing to rebuild). */
    public static void setReloader(Runnable r) { reloader = r; }

    /** Rebuilds the open window on the same page (after the administrator changed the university's name or logo). */
    public static void reloadWindow() { if (reloader != null) reloader.run(); }

    /** Saves the choice for the signed-in user (set after login, null on the login screen). */
    public static void setPersister(java.util.function.Consumer<Language> p) { persister = p; }

    /** Changes the language, remembers it (this computer + the signed-in user), then rebuilds the open window. */
    public static void switchTo(Language l) {
        if (l == current) return;
        set(l);
        rememberLocally(l);
        if (persister != null) persister.accept(l);
        else chosenBeforeLogin = true;                  // chosen on the login screen: kept for this user
        if (reloader != null) reloader.run();
    }

    /** True once if the language was picked on the login screen (so it wins over the saved one). */
    public static boolean takeChoiceMadeBeforeLogin() {
        boolean b = chosenBeforeLogin;
        chosenBeforeLogin = false;
        return b;
    }

    /**
     * Right-to-left for Arabic. Screens add their parts at any time (often after a database load), so
     * instead of orienting each window once, every component added to a window is oriented here.
     */
    private static void installRtlWatcher() {
        if (rtlWatcherInstalled) return;
        rtlWatcherInstalled = true;
        java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(e -> {
            if (e.getID() != java.awt.event.ContainerEvent.COMPONENT_ADDED) return;
            java.awt.event.ContainerEvent ce = (java.awt.event.ContainerEvent) e;
            java.awt.Component child = ce.getChild();
            ComponentOrientation wanted = orientation();
            if (child.getComponentOrientation() != wanted && (rtl() || !child.getComponentOrientation().isLeftToRight())) {
                child.applyComponentOrientation(wanted);
            }
        }, java.awt.AWTEvent.CONTAINER_EVENT_MASK);
    }

    // =====================================================================
    // Translation
    // =====================================================================
    /**
     * The text in the current language. Spaces around the text are kept, so pieces of a sentence
     * ("Sera envoyée à " + n + " étudiants.") can be translated one by one.
     */
    public static String t(String french) {
        if (french == null || current == Language.FR) return french;
        int start = 0, end = french.length();
        while (start < end && Character.isWhitespace(french.charAt(start))) start++;
        while (end > start && Character.isWhitespace(french.charAt(end - 1))) end--;
        if (start == end) return french;
        String core = french.substring(start, end);
        String translated = table.get(core);
        if (translated == null) {
            if (reportedMissing.add(core)) System.err.println("[i18n] " + current.code + " missing: " + core);
            return french;
        }
        return french.substring(0, start) + translated + french.substring(end);
    }

    /**
     * A sentence with values: {@code f("Sera envoyée à {0} étudiants.", n)}. The sentence is translated
     * first, then {0}, {1}... are replaced, so each language can put the values where its grammar wants.
     */
    public static String f(String frenchPattern, Object... args) {
        String s = t(frenchPattern);
        for (int i = 0; i < args.length; i++) s = s.replace("{" + i + "}", String.valueOf(args[i]));
        return s;
    }

    /** A date format in the current language: month and day names, and words like 'à', are translated. */
    public static java.time.format.DateTimeFormatter date(String frenchPattern) {
        return java.time.format.DateTimeFormatter.ofPattern(t(frenchPattern), locale());
    }

    /** For Swing HTML blocks ({@code <div ...>}): right-aligned paragraphs in Arabic. */
    public static String htmlAlign() { return rtl() ? " align='right'" : ""; }

    /** Translates every text of an array (table column titles...). */
    public static String[] all(String... french) {
        String[] out = new String[french.length];
        for (int i = 0; i < french.length; i++) out[i] = t(french[i]);
        return out;
    }

    /** Singular or plural: {@code plural(n, "{0} étudiant", "{0} étudiants")}. */
    public static String plural(int n, String one, String many) {
        return f(n > 1 ? many : one, n);
    }

    // =====================================================================
    // Remembered choice (the login screen opens in the last language used)
    // =====================================================================
    private static final String PREF_KEY = "language";

    public static void rememberLocally(Language l) {
        try {
            Preferences.userNodeForPackage(I18n.class).put(PREF_KEY, l.code);
        } catch (Exception ignored) {
            // preferences unavailable: the choice is simply not remembered
        }
    }

    public static void applyRemembered() {
        String code = "fr";
        try {
            code = Preferences.userNodeForPackage(I18n.class).get(PREF_KEY, "fr");
        } catch (Exception ignored) {
            // keep French
        }
        set(Language.parse(code));
    }

    // =====================================================================
    // Translation files
    // =====================================================================
    /** Reads i18n/xx.txt: "French<TAB>translation" per line, # for comments, \n for a line break. */
    private static Map<String, String> load(String code) {
        Map<String, String> map = new HashMap<>();
        try (InputStream in = I18n.class.getResourceAsStream("/i18n/" + code + ".txt")) {
            if (in == null) {
                System.err.println("[i18n] file i18n/" + code + ".txt not found");
                return map;
            }
            BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            String line;
            while ((line = r.readLine()) != null) {
                if (line.isBlank() || line.startsWith("#")) continue;
                int tab = line.indexOf('\t');
                if (tab <= 0) continue;
                String key = unescape(line.substring(0, tab)).strip();
                String value = unescape(line.substring(tab + 1)).strip();
                if (!value.isEmpty()) map.put(key, value);
            }
        } catch (Exception ex) {
            System.err.println("[i18n] cannot read i18n/" + code + ".txt: " + ex.getMessage());
        }
        return map;
    }

    private static String unescape(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                switch (n) {
                    case 'n' -> b.append('\n');
                    case 't' -> b.append('\t');
                    case '"' -> b.append('"');
                    case '\'' -> b.append('\'');
                    case '\\' -> b.append('\\');
                    case 'u' -> {
                        b.append((char) Integer.parseInt(s.substring(i + 1, i + 5), 16));
                        i += 4;
                    }
                    default -> b.append('\\').append(n);
                }
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }

    /** Oui / Non, Ouvrir / Annuler... of the standard dialogs, in the current language. */
    static final class Dialogs {
        static void apply() {
            String[][] keys = {
                {"OptionPane.yesButtonText", "Oui"}, {"OptionPane.noButtonText", "Non"},
                {"OptionPane.okButtonText", "OK"}, {"OptionPane.cancelButtonText", "Annuler"},
                {"FileChooser.openButtonText", "Ouvrir"}, {"FileChooser.saveButtonText", "Enregistrer"},
                {"FileChooser.cancelButtonText", "Annuler"}, {"FileChooser.openDialogTitleText", "Ouvrir"},
                {"FileChooser.saveDialogTitleText", "Enregistrer"}, {"FileChooser.fileNameLabelText", "Nom du fichier :"},
                {"FileChooser.filesOfTypeLabelText", "Type de fichier :"}, {"FileChooser.lookInLabelText", "Rechercher dans :"},
                {"FileChooser.saveInLabelText", "Enregistrer dans :"}, {"FileChooser.newFolderButtonText", "Nouveau dossier"},
                {"FileChooser.acceptAllFileFilterText", "Tous les fichiers"},
                {"FileChooser.upFolderToolTipText", "Dossier parent"}, {"FileChooser.homeFolderToolTipText", "Dossier personnel"},
                {"FileChooser.newFolderToolTipText", "Nouveau dossier"}, {"FileChooser.listViewButtonToolTipText", "Liste"},
                {"FileChooser.detailsViewButtonToolTipText", "Détails"},
                {"FileChooser.openButtonToolTipText", "Ouvrir le fichier choisi"},
                {"FileChooser.cancelButtonToolTipText", "Fermer sans choisir"},
            };
            for (String[] k : keys) javax.swing.UIManager.put(k[0], t(k[1]));
        }
    }
}
