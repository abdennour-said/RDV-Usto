package ui.common;

import model.User;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.KeyStroke;
import javax.swing.Timer;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;

/**
 * The welcome moment after login: over the freshly opened window, "Bienvenue", "مرحبا" and "Welcome"
 * appear one after another (fade in while rising and growing slightly, then fade out upwards), then the
 * user's photo with "Bonjour, Said", and finally the whole cover fades away to reveal the application.
 *
 * Drawn on the window's glass pane at about 60 frames per second; every movement uses an easing curve,
 * so it starts and stops softly. A click, Space, Enter or Échap skips straight to the final fade.
 */
public final class WelcomeOverlay extends JComponent {
    // timeline, in milliseconds
    private static final String[] WORDS = {"Bienvenue", "مرحبا", "Welcome"};
    private static final int WORD_MS = 820;          // each greeting: in, hold, out
    private static final int GREETING_MS = 1150;     // photo + "Bonjour, …"
    private static final int FADE_MS = 520;          // the cover fades away
    private static final int WORDS_END = WORDS.length * WORD_MS;
    private static final int GREETING_END = WORDS_END + GREETING_MS;
    private static final int TOTAL = GREETING_END + FADE_MS;

    private final JFrame frame;
    private final Component previousGlass;
    private final User user;
    private final String firstName;
    private final Timer timer = new Timer(15, e -> tick());
    private long start;
    private int skipAt = -1;                          // time (ms) at which the user asked to skip
    private int elapsed;

    /** Plays the welcome over this window. Call right after the window became visible. */
    public static void play(JFrame frame, User user) {
        new WelcomeOverlay(frame, user).begin();
    }

    private WelcomeOverlay(JFrame frame, User user) {
        this.frame = frame;
        this.user = user;
        this.previousGlass = frame.getGlassPane();
        String[] parts = user.fullName().trim().split("\\s+");
        this.firstName = parts.length == 0 ? "" : parts[0];
        setOpaque(false);
        setFocusable(true);
        getAccessibleContext().setAccessibleName(I18n.t("Bienvenue, ") + user.fullName());

        // the cover catches the clicks (nothing underneath can be pressed by accident) and skips
        addMouseListener(new MouseAdapter() {
            @Override public void mousePressed(MouseEvent e) { skip(); }
        });
        addMouseMotionListener(new MouseAdapter() {});
        for (String key : new String[]{"ESCAPE", "SPACE", "ENTER"}) {
            getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key), "skip");
        }
        getActionMap().put("skip", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { skip(); }
        });
    }

    /** A plain JComponent has no accessibility description: give it one so it can be named. */
    @Override public javax.accessibility.AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                @Override public javax.accessibility.AccessibleRole getAccessibleRole() {
                    return javax.accessibility.AccessibleRole.PANEL;
                }
            };
        }
        return accessibleContext;
    }

    private void begin() {
        frame.setGlassPane(this);
        setVisible(true);
        requestFocusInWindow();
        start = System.nanoTime();
        timer.start();
    }

    private void skip() {
        if (skipAt < 0 && elapsed < GREETING_END) skipAt = elapsed;
    }

    private void tick() {
        elapsed = (int) ((System.nanoTime() - start) / 1_000_000);
        if (now() >= TOTAL) {
            timer.stop();
            setVisible(false);
            frame.setGlassPane(previousGlass);
            frame.getContentPane().requestFocusInWindow();
            return;
        }
        repaint();
    }

    /** Position on the timeline; after a skip it jumps to the start of the final fade. */
    private int now() {
        if (skipAt < 0) return elapsed;
        return GREETING_END + (elapsed - skipAt);
    }

    // =====================================================================
    // Drawing
    // =====================================================================
    @Override protected void paintComponent(Graphics g) {
        int t = now();
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        int w = getWidth(), h = getHeight();

        // the whole cover fades away at the end
        float cover = t < GREETING_END ? 1f : 1f - easeInOut(clamp((t - GREETING_END) / (float) FADE_MS));
        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, cover));

        // background: the theme's gradient, with two soft circles drifting very slowly
        g2.setPaint(new GradientPaint(0, 0, Theme.PRIMARY, w, h, Theme.GRADIENT_END));
        g2.fillRect(0, 0, w, h);
        float drift = t / (float) TOTAL;
        g2.setColor(new Color(255, 255, 255, 16));
        g2.fill(new Ellipse2D.Float(w * 0.62f - drift * 30, -h * 0.18f + drift * 20, h * 0.75f, h * 0.75f));
        g2.fill(new Ellipse2D.Float(-h * 0.2f + drift * 25, h * 0.55f - drift * 15, h * 0.6f, h * 0.6f));

        if (t < WORDS_END) {
            int i = t / WORD_MS;
            drawWord(g2, WORDS[i], (t % WORD_MS) / (float) WORD_MS, w, h, cover, i == 1);
        } else {
            drawGreeting(g2, clamp((t - WORDS_END) / (float) GREETING_MS), w, h, cover);
        }

        // a discreet hint, only while it is worth skipping
        if (t < GREETING_END - 300) {
            setAlpha(g2, cover * 0.55f);
            g2.setFont(Theme.font(Font.PLAIN, 12));
            g2.setColor(Color.WHITE);
            String hint = I18n.t("Cliquez ou appuyez sur Échap pour passer");
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(hint, (w - fm.stringWidth(hint)) / 2, h - 36);
        }
        g2.dispose();
    }

    /**
     * One greeting. p goes 0 → 1 over its slot: the first 38 % it rises in (16 px, 96 % → 100 % size),
     * then it holds, and the last 30 % it fades out while drifting up a little.
     */
    private void drawWord(Graphics2D g2, String word, float p, int w, int h, float cover, boolean arabic) {
        float in = easeOut(clamp(p / 0.38f));
        float out = easeIn(clamp((p - 0.70f) / 0.30f));
        float alpha = in * (1f - out);
        float dy = (1f - in) * 16f - out * 12f;
        float scale = 0.96f + 0.04f * in;

        Font font = arabic ? Theme.arabicFont(Font.BOLD, 72) : Theme.font(Font.BOLD, 72);
        Graphics2D t = (Graphics2D) g2.create();
        setAlpha(t, cover * alpha);
        t.translate(w / 2.0, h / 2.0 + dy);
        t.scale(scale, scale);
        t.setFont(font);
        t.setColor(Color.WHITE);
        FontMetrics fm = t.getFontMetrics();
        t.drawString(word, -fm.stringWidth(word) / 2f, fm.getAscent() / 2f - fm.getDescent() / 2f);
        t.dispose();
    }

    /** Photo, then "Bonjour, Said" and the role, each arriving a little after the previous one. */
    private void drawGreeting(Graphics2D g2, float p, int w, int h, float cover) {
        float photo = easeOut(clamp(p / 0.35f));
        float title = easeOut(clamp((p - 0.12f) / 0.35f));
        float role = easeOut(clamp((p - 0.24f) / 0.35f));
        int cx = w / 2, cy = h / 2;

        // photo (or initials), growing from 90 % with a soft white ring
        int size = 108;
        Graphics2D a = (Graphics2D) g2.create();
        setAlpha(a, cover * photo);
        a.translate(cx, cy - 70 + (1f - photo) * 14);
        a.scale(0.9 + 0.1 * photo, 0.9 + 0.1 * photo);
        a.setColor(new Color(255, 255, 255, 60));
        a.fill(new Ellipse2D.Float(-size / 2f - 6, -size / 2f - 6, size + 12, size + 12));
        BufferedImage img = Avatars.get(user.id());
        if (img != null) {
            a.setClip(new Ellipse2D.Float(-size / 2f, -size / 2f, size, size));
            a.drawImage(img, -size / 2, -size / 2, size, size, null);
            a.setClip(null);
        } else {
            a.setColor(Color.WHITE);
            a.fill(new Ellipse2D.Float(-size / 2f, -size / 2f, size, size));
            a.setColor(Theme.PRIMARY);
            a.setFont(Theme.font(Font.BOLD, 40));
            String ini = AvatarView.initials(user.fullName());
            FontMetrics fm = a.getFontMetrics();
            a.drawString(ini, -fm.stringWidth(ini) / 2f, fm.getAscent() / 2f - fm.getDescent() / 2f);
        }
        a.dispose();

        centered(g2, I18n.t("Bonjour, ") + firstName, Theme.font(Font.BOLD, 40), Color.WHITE,
                cx, cy + 34 + (1f - title) * 12, cover * title);
        centered(g2, TopBar.roleLabel(user.role()), Theme.font(Font.PLAIN, 16), new Color(255, 255, 255, 210),
                cx, cy + 74 + (1f - role) * 10, cover * role);
    }

    private static void centered(Graphics2D g2, String text, Font f, Color c, int cx, float baseline, float alpha) {
        Graphics2D t = (Graphics2D) g2.create();
        setAlpha(t, alpha);
        t.setFont(f);
        t.setColor(c);
        FontMetrics fm = t.getFontMetrics();
        t.drawString(text, cx - fm.stringWidth(text) / 2f, baseline);
        t.dispose();
    }

    // =====================================================================
    // Easing (0 → 1): slow start and/or slow end, like natural motion
    // =====================================================================
    private static float easeOut(float x) { return 1f - (float) Math.pow(1 - x, 3); }
    private static float easeIn(float x) { return x * x * x; }
    private static float easeInOut(float x) {
        return x < 0.5f ? 4 * x * x * x : 1f - (float) Math.pow(-2 * x + 2, 3) / 2f;
    }
    private static float clamp(float x) { return Math.max(0f, Math.min(1f, x)); }

    private static void setAlpha(Graphics2D g2, float a) {
        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, clamp(a)));
    }
}
