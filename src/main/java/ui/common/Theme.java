package ui.common;

import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.themes.FlatMacDarkLaf;
import com.formdev.flatlaf.themes.FlatMacLightLaf;

import javax.swing.UIManager;
import javax.swing.plaf.ColorUIResource;
import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.prefs.Preferences;

/**
 * Colours and fonts of the whole application, with two modes (Clair / Sombre) and four accent colours.
 * The look follows Apple's interface guidelines (December 2026 redesign): Apple's neutral greys
 * (page #F5F5F7, white cards, text #1D1D1F, hairline separators), one system accent colour used for
 * buttons, selection and links, and FlatLaf's macOS look for the standard controls.
 *
 * How switching works: every colour below is a {@link LiveColor}. Its object never changes, only its
 * value, so a screen that stored {@code Theme.PRIMARY} (even in a {@code static final} field) shows the new
 * colour at its next repaint. {@link #apply} sets the new values, switches FlatLaf (light or dark
 * text fields, lists, scroll bars...) and repaints every open window.
 */
public final class Theme {
    /** Fonts already made (first in the class: the fonts below are built with it). */
    private static final java.util.Map<String, Font> FONTS = new java.util.concurrent.ConcurrentHashMap<>();
    // ---------- fonts ----------
    /** Shipped with the app (/fonts, Open Font License): used for Latin text where there is no system font. */
    private static final String GEIST = register("Geist-Regular.ttf", "Geist-Bold.ttf");
    /**
     * French and English: the computer's own interface font, as Apple recommends (San Francisco on a Mac,
     * Segoe UI on Windows); it is drawn for the screen at every size. Geist elsewhere.
     */
    private static final String LATIN = systemFamily();
    /** Tajawal: Arabic (it also has Latin letters, so "RDV-0013" or "Scolarité" stay in the same style). */
    private static final String ARABIC = register("Tajawal-Regular.ttf", "Tajawal-Bold.ttf");
    private static String family = LATIN;

    /** Clair / Sombre. */
    public enum Mode {
        LIGHT("Clair"), DARK("Sombre");
        private final String frLabel;
        public String label() { return I18n.t(frLabel); }
        Mode(String label) { this.frLabel = label; }
    }

    /**
     * Accent colour: buttons, selection, links, banners — Apple's system colours (blue, green, pink, brown).
     * Values: light PRIMARY, light ACCENT, dark PRIMARY, dark ACCENT. Blue is the default.
     */
    public enum Accent {
        BLEU("Bleu", 0x007AFF, 0x007AFF, 0x0A84FF, 0x0A84FF),
        VERT("Vert", 0x248A3D, 0x248A3D, 0x30D158, 0x30D158),
        BORDEAUX("Bordeaux", 0xC9234D, 0xC9234D, 0xFF375F, 0xFF375F),
        BRUN("Brun", 0x8B6A45, 0xA2845E, 0xAC8E68, 0xC4A47C);

        private final String frLabel;
        public String label() { return I18n.t(frLabel); }
        final int lightPrimary, lightAccent, darkPrimary, darkAccent;
        Accent(String label, int lp, int la, int dp, int da) {
            this.frLabel = label;
            lightPrimary = lp; lightAccent = la; darkPrimary = dp; darkAccent = da;
        }
        /** The colour shown on the accent swatch. */
        public Color swatch() { return new Color(lightAccent); }

        /** The accent's darkest colour (the logo's ring is drawn in it). */
        public int deep() { return lightPrimary; }

        /** The accent's own colour (the logo's light disc is a pale tint of it). */
        public int tone() { return lightAccent; }
    }

    // ---------- neutrals ----------
    public static final Color CREAM   = new LiveColor(0xFAF6F0);   // page background
    public static final Color SURFACE = new LiveColor(0xFFFEFB);   // cards
    public static final Color SIDEBAR = new LiveColor(0xEBEBF0);   // the side menu, from the top to the bottom of the window
    public static final Color SIDEBAR_SELECTED = new LiveColor(0xDCDCE1);   // the selected menu entry
    public static final Color SOFT    = new LiveColor(0xF0E8DD);   // table header, quiet fills
    public static final Color BORDER  = new LiveColor(0xE4DBD0);
    public static final Color DARK    = new LiveColor(0x2C1A10);   // main text
    public static final Color MUTED   = new LiveColor(0x75685F);   // secondary text
    public static final Color DISABLED = new LiveColor(0xC9BDB3);  // days you cannot pick, disabled text
    // ---------- accent ----------
    public static final Color PRIMARY = new LiveColor(0x4A2E22);   // primary buttons, dark bars
    public static final Color PRIMARY_HOVER = new LiveColor(0x5C3A2A);
    /** The accent colour for TEXT (chips, counts, small titles): PRIMARY in light mode, a lighter shade in dark mode. */
    public static final Color PRIMARY_TEXT = new LiveColor(0x4A2E22);
    /** Edges of text fields, lists and spinners: always visible against the page (3:1). */
    public static final Color FIELD_BORDER = new LiveColor(0x9C8F84);
    public static final Color ACCENT  = new LiveColor(0xA36C3D);   // links, highlights
    public static final Color PEACH   = new LiveColor(0xF5E8D7);   // selected rows, active menu entry
    public static final Color HOVER   = new LiveColor(0xF0E8DD);   // under the mouse: a lighter tint of the accent
    public static final Color WARM_BORDER = new LiveColor(0xE4C9A8);
    public static final Color HIGHLIGHT = new LiveColor(0xFBF3E8); // unread notification
    public static final Color GRADIENT_END = new LiveColor(0x7A4E34); // banners: PRIMARY -> GRADIENT_END
    // ---------- meaning ----------
    public static final Color SUCCESS = new LiveColor(0x35614A);
    public static final Color SUCCESS_BG = new LiveColor(0xE1EEE5);
    public static final Color ERROR = new LiveColor(0xB3261E);
    public static final Color ERROR_BG = new LiveColor(0xF6DEDA);
    public static final Color WARNING = new LiveColor(0x8A5A1E);
    public static final Color WARNING_BG = new LiveColor(0xFBEBD0);
    public static final Color NEUTRAL_BG = new LiveColor(0xECE7E2);
    public static final Color WHITE   = Color.WHITE;

    // not final: they follow the language (Geist, or Tajawal in Arabic); windows are rebuilt on a change
    public static Font TITLE = make(family, Font.BOLD, 22);
    public static Font BODY  = make(family, Font.PLAIN, 14);
    public static Font SMALL = make(family, Font.PLAIN, 12);

    private static Mode mode = Mode.LIGHT;
    private static Accent accent = Accent.BLEU;

    public static Font font(int style, int size) { return make(family, style, size); }

    /**
     * The system font, for symbols that Geist or Tajawal do not have (✓ ✕ ↗ ↑ ↓): Java finds those
     * characters in the computer's fonts.
     */
    public static Font symbolFont(int style, int size) { return new Font(Font.DIALOG, style, size); }

    /** A ✓ for HTML texts, drawn with the system font (the text around it keeps the app's font). */
    public static String checkHtml() { return "<span style='font-family:Dialog'>✓</span>"; }

    /** The Arabic font, whatever the current language (e.g. the Arabic word of the welcome animation). */
    public static Font arabicFont(int style, int size) { return make(ARABIC, style, size); }


    /**
     * A font with Apple's size-specific letter spacing: large titles tighter (letters read too far apart
     * as they grow), small text slightly looser (easier to read), body text unchanged. Never on Arabic:
     * its letters are joined, spacing would cut them apart. Fonts are kept, so painting stays fast.
     */
    private static Font make(String fam, int style, int size) {
        return FONTS.computeIfAbsent(fam + "|" + style + "|" + size, k -> {
            Font f = new Font(fam, style, size);
            float tracking = fam.equals(ARABIC) ? 0f : tracking(size);
            if (tracking == 0f) return f;
            java.util.Map<java.awt.font.TextAttribute, Object> a = new java.util.HashMap<>();
            a.put(java.awt.font.TextAttribute.TRACKING, tracking);
            return f.deriveFont(a);
        });
    }

    /** Letter spacing for a size, in fractions of an em (Apple's text styles, rounded). */
    static float tracking(int size) {
        if (size >= 32) return -0.024f;
        if (size >= 26) return -0.02f;
        if (size >= 20) return -0.014f;
        if (size >= 17) return -0.008f;
        if (size <= 11) return 0.012f;
        if (size <= 12) return 0.006f;
        return 0f;
    }

    /** The interface font of the computer, or Geist when there is none that Java can use. */
    private static String systemFamily() {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (os.contains("mac") && new Font(".AppleSystemUIFont", Font.PLAIN, 13).getFamily().equals(".AppleSystemUIFont")) {
            return ".AppleSystemUIFont";                    // San Francisco
        }
        if (os.contains("win")) {
            for (String f : GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()) {
                if (f.equals("Segoe UI")) return f;
            }
        }
        return GEIST;
    }

    /**
     * Picks the font of the language: Tajawal for Arabic, Geist otherwise. Sets FlatLaf's default font
     * too (tables, lists, dialogs...). Called by {@link I18n#set}; the open window is rebuilt after it.
     */
    static void applyFonts(boolean arabic) {
        String wanted = arabic ? ARABIC : LATIN;
        boolean changed = !wanted.equals(family);
        family = wanted;
        TITLE = make(family, Font.BOLD, 22);
        BODY = make(family, Font.PLAIN, 14);
        SMALL = make(family, Font.PLAIN, 12);
        UIManager.put("defaultFont", new javax.swing.plaf.FontUIResource(make(family, Font.PLAIN, 13)));
        if (changed && UIManager.getLookAndFeel() instanceof FlatLaf) {
            if (mode == Mode.DARK) FlatMacDarkLaf.setup(); else FlatMacLightLaf.setup();   // FlatLaf keeps fonts it already made
        }
    }

    /** Loads a font shipped in /fonts and returns its family name (a system font if it cannot be read). */
    private static String register(String... files) {
        String name = null;
        GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
        for (String file : files) {
            try (java.io.InputStream in = Theme.class.getResourceAsStream("/fonts/" + file)) {
                if (in == null) continue;
                Font f = Font.createFont(Font.TRUETYPE_FONT, in);
                ge.registerFont(f);
                if (name == null) name = f.getFamily();
            } catch (Exception ex) {
                System.err.println("Font " + file + ": " + ex.getMessage());
            }
        }
        return name != null ? name : pickFamily();
    }
    public static Mode mode() { return mode; }
    public static Accent accent() { return accent; }
    public static boolean isDark() { return mode == Mode.DARK; }

    // =====================================================================
    // Switching
    // =====================================================================
    /** Sets the colours, the matching FlatLaf look, and repaints every open window. Call on the interface thread. */
    public static void apply(Mode m, Accent a) {
        mode = m == null ? Mode.LIGHT : m;
        accent = a == null ? Accent.BLEU : a;
        Brand.updateDockIcon();                               // the Dock / taskbar icon takes the new colour too
        boolean dark = mode == Mode.DARK;

        int primary = dark ? accent.darkPrimary : accent.lightPrimary;
        int acc = dark ? accent.darkAccent : accent.lightAccent;

        // Apple's neutrals, the same for every accent: grouped background, white (or dark grey) cards,
        // label / secondary label colours and hairline separators
        set(CREAM,    dark ? 0x161618 : 0xF2F2F7);
        set(SURFACE,  dark ? 0x2A2A2D : 0xFFFFFF);
        set(SOFT,     dark ? 0x38383B : 0xF2F2F7);
        set(BORDER,   dark ? 0x3A3A3C : 0xE5E5EA);
        set(SIDEBAR,  dark ? 0x202022 : 0xEBEBF0);
        set(SIDEBAR_SELECTED, dark ? 0x38383B : 0xDCDCE1);
        set(DARK,     dark ? 0xF5F5F7 : 0x1D1D1F);
        set(MUTED,    dark ? 0xAEAEB2 : 0x6C6C70);
        set(DISABLED, dark ? 0x48484A : 0xC7C7CC);
        int surface = SURFACE.getRGB();
        set(PRIMARY, primary);
        set(PRIMARY_HOVER, mix(dark ? 0xFFFFFF : 0x000000, primary, 0.10));   // pressed / hover: a touch deeper
        set(ACCENT, acc);
        set(PEACH, mix(acc, surface, dark ? 0.26 : 0.13));     // selection: a soft tint of the accent
        set(HOVER, mix(dark ? 0xFFFFFF : 0x000000, surface, dark ? 0.07 : 0.045));   // hover: neutral, never looks selected
        set(WARM_BORDER, mix(acc, surface, dark ? 0.45 : 0.30));
        set(HIGHLIGHT, mix(acc, surface, dark ? 0.14 : 0.06));
        set(GRADIENT_END, mix(0x5856D6, primary, 0.55));       // banners: accent towards indigo

        // Apple's system green / red / orange, with their pale backgrounds
        set(SUCCESS,    dark ? 0x30D158 : 0x248A3D);
        set(SUCCESS_BG, dark ? 0x12351F : 0xE4F6E8);
        set(ERROR,      dark ? 0xFF6961 : 0xD70015);
        set(ERROR_BG,   dark ? 0x45191A : 0xFDE8EA);
        set(WARNING,    dark ? 0xFFB340 : 0xB25000);
        set(WARNING_BG, dark ? 0x45320F : 0xFFF2DD);
        set(NEUTRAL_BG, dark ? 0x3A3A3C : 0xE9E9EE);

        // ---------- contrast (WCAG AA): every text colour reaches 4.5:1 on each background it is used on ----------
        int[] pages = {CREAM.getRGB(), SURFACE.getRGB(), SOFT.getRGB(), PEACH.getRGB(), HIGHLIGHT.getRGB(), NEUTRAL_BG.getRGB(), SIDEBAR_SELECTED.getRGB()};
        set(MUTED, readable(MUTED.getRGB(), dark, 4.6, pages));
        set(ACCENT, readable(acc, dark, 4.6, CREAM.getRGB(), SURFACE.getRGB(), SOFT.getRGB(), HIGHLIGHT.getRGB()));
        if (dark) {
            // dark mode: buttons keep white text, so their colour is deepened until white reads on it
            set(PRIMARY, readable(primary, false, 4.6, 0xFFFFFF));
            set(PRIMARY_HOVER, readable(mix(primary, 0xFFFFFF, 0.90), false, 4.6, 0xFFFFFF));
            set(PRIMARY_TEXT, readable(acc, true, 4.6, pages));          // text in the accent colour: lighter
        } else {
            // buttons carry white text: Apple's system blue (#007AFF) is deepened just enough to read (≈ #0071E3)
            set(PRIMARY, readable(primary, false, 4.6, 0xFFFFFF));
            set(PRIMARY_HOVER, readable(mix(0x000000, PRIMARY.getRGB(), 0.10), false, 4.6, 0xFFFFFF));
            set(PRIMARY_TEXT, readable(primary, false, 4.6, pages));
        }
        // banners fade from PRIMARY to GRADIENT_END under white text: the light end must stay dark enough
        set(GRADIENT_END, readable(GRADIENT_END.getRGB(), false, 4.6, 0xFFFFFF));
        set(FIELD_BORDER, readable(BORDER.getRGB(), dark, 3.0, SURFACE.getRGB(), CREAM.getRGB()));
        set(SUCCESS, readable(SUCCESS.getRGB(), dark, 4.6, SUCCESS_BG.getRGB(), SURFACE.getRGB(), CREAM.getRGB()));
        set(ERROR, readable(ERROR.getRGB(), dark, 4.6, ERROR_BG.getRGB(), SURFACE.getRGB(), CREAM.getRGB()));
        set(WARNING, readable(WARNING.getRGB(), dark, 4.6, WARNING_BG.getRGB(), SURFACE.getRGB(), CREAM.getRGB(), HIGHLIGHT.getRGB()));

        // standard Swing parts (text fields, lists, menus, scroll bars, dialogs) follow the same palette
        if (dark) FlatMacDarkLaf.setup(); else FlatMacLightLaf.setup();
        UIManager.put("Component.arc", 10);
        UIManager.put("TextComponent.arc", 10);
        UIManager.put("CheckBox.arc", 6);
        UIManager.put("ScrollBar.width", 10);                    // thin rounded scroll bars, as on macOS
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.thumbInsets", new java.awt.Insets(2, 2, 2, 2));
        UIManager.put("ScrollBar.showButtons", false);
        UIManager.put("Component.focusWidth", 2);                // a clear focus ring for the keyboard
        UIManager.put("Component.innerFocusWidth", 0);
        for (String key : new String[]{"Panel.background", "Viewport.background", "ScrollPane.background",
                "OptionPane.background", "RootPane.background"}) ui(key, CREAM);
        for (String key : new String[]{"TextField.background", "PasswordField.background", "TextArea.background",
                "FormattedTextField.background", "ComboBox.background", "Spinner.background"}) ui(key, SOFT);   // filled fields (USTO-Pay)
        for (String key : new String[]{"List.background",
                "Table.background", "PopupMenu.background", "MenuItem.background", "ToolTip.background",
                "EditorPane.background"}) ui(key, SURFACE);
        UIManager.put("TextComponent.arc", 12);
        UIManager.put("Component.arc", 12);
        for (String key : new String[]{"Label.foreground", "TextField.foreground", "PasswordField.foreground",
                "TextArea.foreground", "ComboBox.foreground", "List.foreground", "Table.foreground",
                "MenuItem.foreground", "ToolTip.foreground", "OptionPane.messageForeground"}) ui(key, DARK);
        // hint text in empty fields: clearly lighter than typed text (Apple's "placeholder" grey), and the same
        // in every kind of field (the password field had FlatLaf's own grey, the e-mail field the darker MUTED)
        Color placeholder = new LiveColor(dark ? 0x7C7C80 : 0x8E8E93);
        for (String key : new String[]{"TextField.placeholderForeground", "PasswordField.placeholderForeground",
                "FormattedTextField.placeholderForeground", "TextArea.placeholderForeground",
                "TextPane.placeholderForeground", "EditorPane.placeholderForeground",
                "ComboBox.placeholderForeground", "Spinner.placeholderForeground"}) ui(key, placeholder);
        // filled fields: a light edge only (the grey fill shows the field); the accent ring when typing in it
        ui("Component.borderColor", new LiveColor(mix(dark ? 0xFFFFFF : 0x000000, SOFT.getRGB(), dark ? 0.10 : 0.09)));
        ui("ComboBox.buttonBackground", SOFT);
        ui("ComboBox.buttonEditableBackground", SOFT);
        ui("Component.focusedBorderColor", ACCENT);
        ui("Component.focusColor", ACCENT);
        ui("Table.gridColor", BORDER);
        ui("MenuItem.selectionBackground", PEACH);
        ui("MenuItem.selectionForeground", DARK);
        ui("List.selectionBackground", PEACH);
        ui("List.selectionForeground", DARK);
        ui("ComboBox.selectionBackground", PEACH);
        ui("ComboBox.selectionForeground", DARK);
        ui("Separator.foreground", BORDER);
        // every ordinary button: the tinted style of Buttons.secondary (no white box with a grey outline);
        // the window's default button (Enter) is filled with the accent
        ui("Button.background", PEACH);
        ui("Button.foreground", PRIMARY_TEXT);
        ui("Button.hoverBackground", new LiveColor(mix(PRIMARY.getRGB(), PEACH.getRGB(), 0.10)));
        ui("Button.pressedBackground", new LiveColor(mix(PRIMARY.getRGB(), PEACH.getRGB(), 0.16)));
        ui("Button.disabledBackground", NEUTRAL_BG);
        ui("Button.disabledText", MUTED);
        ui("Button.default.background", PRIMARY);
        ui("Button.default.foreground", WHITE);
        ui("Button.default.hoverBackground", PRIMARY_HOVER);
        UIManager.put("Button.borderWidth", 0);
        UIManager.put("Button.default.borderWidth", 0);
        UIManager.put("Button.arc", 12);
        FlatLaf.updateUI();                       // every open window takes the new look
    }

    /** Remembers the choice on this computer, so the login window opens in the last theme used. */
    public static void rememberLocally() {
        Preferences p = Preferences.userNodeForPackage(Theme.class);
        p.put("mode", mode.name());
        p.put("accent", accent.name());
    }

    /**
     * The colour {@code rgb}, made darker (light mode) or lighter (dark mode) step by step until its
     * contrast ratio reaches {@code target} against every one of {@code backgrounds}.
     */
    private static int readable(int rgb, boolean lighten, double target, int... backgrounds) {
        int c = rgb & 0xFFFFFF;
        for (int step = 0; step < 50 && worst(c, backgrounds) < target; step++) {
            c = mix(lighten ? 0xFFFFFF : 0x000000, c, 0.06);
        }
        return c;
    }

    private static double worst(int c, int... backgrounds) {
        double min = Double.MAX_VALUE;
        for (int b : backgrounds) min = Math.min(min, contrast(c, b));
        return min;
    }

    /** WCAG contrast ratio between two colours (1 to 21). */
    /**
     * Where to draw a line of text so it sits in the middle of {@code height} pixels. The usual
     * "(height - fm.getHeight()) / 2 + ascent" counts the font's leading: Tajawal (Arabic) has some,
     * which drew every Arabic label 2 pixels above its icon. Geist has none, so Latin text is unchanged.
     */
    public static int baseline(java.awt.FontMetrics fm, int height) {
        int y = (height + fm.getAscent() - fm.getDescent()) / 2;
        // Arabic letters are short and sit on the line: their visual middle is lower than a Latin word's
        if (fm.getFont().getFamily().toLowerCase(java.util.Locale.ROOT).contains("tajawal")) y += Math.round(fm.getFont().getSize2D() / 7f);
        return y;
    }

    public static double contrast(int a, int b) {
        double la = luminance(a), lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    private static double luminance(int rgb) {
        double[] v = {(rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF};
        for (int i = 0; i < 3; i++) {
            double x = v[i] / 255;
            v[i] = x <= 0.03928 ? x / 12.92 : Math.pow((x + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2];
    }

    /** The theme last used on this computer (light / brown the first time). */
    public static void applyRemembered() {
        Preferences p = Preferences.userNodeForPackage(Theme.class);
        apply(parseMode(p.get("mode", "LIGHT")), parseAccent(p.get("accent", "BLEU")));
    }

    public static Mode parseMode(String s) {
        try { return Mode.valueOf(s); } catch (Exception e) { return Mode.LIGHT; }
    }

    public static Accent parseAccent(String s) {
        try { return Accent.valueOf(s); } catch (Exception e) { return Accent.BLEU; }
    }

    private static void set(Color c, int rgb) { ((LiveColor) c).set(rgb); }

    private static void ui(String key, Color live) { UIManager.put(key, new ColorUIResource(live.getRGB())); }

    /** {@code part} of colour a, the rest of colour b (0.2 = 20 % a, 80 % b). */
    private static int mix(int a, int b, double part) {
        int r = (int) Math.round(((a >> 16) & 0xFF) * part + ((b >> 16) & 0xFF) * (1 - part));
        int g = (int) Math.round(((a >> 8) & 0xFF) * part + ((b >> 8) & 0xFF) * (1 - part));
        int bl = (int) Math.round((a & 0xFF) * part + (b & 0xFF) * (1 - part));
        return (r << 16) | (g << 8) | bl;
    }

    /**
     * A colour whose value can change. Java draws a colour through {@code getRGB()}, so every component that
     * holds this object paints the new value at its next repaint.
     */
    static final class LiveColor extends Color {
        private volatile int rgb;

        LiveColor(int rgb) {
            super(rgb);
            this.rgb = 0xFF000000 | rgb;
        }

        void set(int rgb) { this.rgb = 0xFF000000 | rgb; }

        @Override public int getRGB() { return rgb; }
        @Override public int hashCode() { return rgb; }
    }

    private static String pickFamily() {
        Set<String> names = new HashSet<>(Arrays.asList(
            GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
        for (String f : new String[]{"Inter", "Inter 18pt", "Inter Variable", "Helvetica Neue"}) {
            if (names.contains(f)) return f;
        }
        return Font.SANS_SERIF;
    }

    private Theme() {}
}
