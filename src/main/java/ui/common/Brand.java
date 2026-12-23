package ui.common;

import model.Branding;

import javax.imageio.ImageIO;
import javax.swing.ImageIcon;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URL;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The university's name and logo as the administrator set them ("Paramètres › Identité"), for every
 * screen: top bar, footer, login, window titles, welcome. The logo is always drawn without background.
 * Read once at start ({@link #reload}) and again after the administrator saves.
 */
public final class Brand {
    private Brand() {}

    private static volatile Branding current = Branding.DEFAULT;
    private static volatile BufferedImage logo;                       // without background, square
    private static final Map<Integer, ImageIcon> icons = new ConcurrentHashMap<>();

    /** Reads the name and logo from the database (call off the interface thread when you can). */
    public static void reload() {
        current = new dao.BrandingDao().load();
        logo = null;
        icons.clear();
        tinted.clear();
    }

    /** "USTO-MB". */
    public static String shortName() { return current.shortName(); }

    /** The full name in the interface language (French when no translation was given). */
    public static String fullName() {
        String n = switch (I18n.language()) {
            case AR -> current.fullNameAr();
            case EN -> current.fullNameEn();
            default -> null;
        };
        return n == null || n.isBlank() ? current.fullName() : n;
    }

    /** The full name in capitals (the small line under the short name); Arabic has no capitals. */
    public static String fullNameCaps() { return I18n.rtl() ? fullName() : fullName().toUpperCase(I18n.locale()); }

    public static Branding current() { return current; }

    /**
     * The logo, size x size, without background (null when there is none at all). It is a live icon: it asks
     * for the picture each time, so a logo the administrator changes shows at once.
     */
    public static javax.swing.Icon logo(int size) {
        if (logoImage() == null) return null;
        return new LiveLogo(size);
    }

    /** Pictures already made, per size. */
    private static final Map<String, BufferedImage> tinted = new ConcurrentHashMap<>();

    /**
     * The logo at this size, always in its own colours: the RDV USTO logo (calendar + USTO tower) is one
     * fixed design, never recoloured with the accent. The administrator's own logo also keeps its colours.
     */
    static BufferedImage logoFor(int size) {
        BufferedImage img = logoImage();
        if (img == null) return null;
        String key = (current.logo() != null ? "own" : "shipped") + "|" + size;
        return tinted.computeIfAbsent(key, k -> LogoImages.scale(img, size));
    }

    /** An icon that asks for the right picture each time it is painted. */
    private static final class LiveLogo implements javax.swing.Icon {
        private final int size;
        LiveLogo(int size) { this.size = size; }
        @Override public int getIconWidth() { return size; }
        @Override public int getIconHeight() { return size; }
        @Override public void paintIcon(java.awt.Component c, java.awt.Graphics g, int x, int y) {
            BufferedImage img = logoFor(size);
            if (img != null) g.drawImage(img, x, y, size, size, null);
        }
    }

    /** The full-size logo without background: the administrator's, or the one shipped with the application. */
    public static BufferedImage logoImage() {
        BufferedImage l = logo;
        if (l != null) return l;
        try {
            if (current.logo() != null) {                 // the administrator's: kept as saved (cleaned at upload if asked)
                BufferedImage saved = ImageIO.read(new ByteArrayInputStream(current.logo()));
                if (saved != null) {
                    logo = LogoImages.square(LogoImages.argb(saved));
                    return logo;
                }
            }
            URL url = Brand.class.getResource("/images/logo-usto.png");
            BufferedImage shipped = url == null ? null : ImageIO.read(url);
            if (shipped == null) return null;
            logo = LogoImages.removeBackground(shipped);    // the shipped logo has a white background
            return logo;
        } catch (Exception ex) {
            System.err.println("Logo not read: " + ex.getMessage());
            return null;
        }
    }

    /**
     * The application's icon while it runs: the logo alone, in its own colours. On a Mac the
     * Dock then shows the logo itself, not the system's white rounded plate (macOS 26 puts a plate behind an
     * installed app's icon file, but shows a running app's own picture as it is). On Windows and Linux it is
     * the icon of the windows in the taskbar.
     */
    public static void updateDockIcon() {
        BufferedImage img;
        try {
            img = logoFor(512);
        } catch (Exception ex) {
            return;
        }
        if (img == null) return;
        try {
            if (java.awt.Taskbar.isTaskbarSupported() && java.awt.Taskbar.getTaskbar().isSupported(java.awt.Taskbar.Feature.ICON_IMAGE)) {
                java.awt.Taskbar.getTaskbar().setIconImage(img);
            }
        } catch (UnsupportedOperationException | SecurityException ignored) {
            // no Dock or taskbar to talk to
        }
        java.util.List<java.awt.Image> sizes = java.util.List.of(logoFor(16), logoFor(32), logoFor(64), logoFor(128));
        for (java.awt.Window w : java.awt.Window.getWindows()) w.setIconImages(sizes);
        windowIcons = sizes;
    }

    /** The window icons (Windows / Linux taskbar), also given to windows opened later. */
    private static volatile java.util.List<java.awt.Image> windowIcons;

    public static java.util.List<java.awt.Image> windowIcons() { return windowIcons; }
}
