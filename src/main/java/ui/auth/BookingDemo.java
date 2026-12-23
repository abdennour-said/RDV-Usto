package ui.auth;

import ui.common.Depth;
import ui.common.I18n;
import ui.common.Motion;
import ui.common.ServiceIcon;
import ui.common.Theme;

import javax.swing.JComponent;
import javax.swing.Timer;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * The login page's live demo: a card that books an appointment by itself, in the app's real steps
 * (service, day, time, confirmed), then starts again with another service. It shows a new student what the
 * portal does before they sign in. Decoration only (not read by screen readers, never takes the focus).
 * With reduced motion it stays on the "confirmed" step.
 */
final class BookingDemo extends JComponent {
    private record Svc(String key, int day, int time) {}

    /** The four services shown, in their tiles' order; each round picks the next one. */
    private static final Svc[] SERVICES = {
        new Svc("Scolarité", 2, 3),
        new Svc("Orientation & insertion", 3, 6),
        new Svc("Vie étudiante", 1, 1),
        new Svc("Relations internationales", 4, 4),
    };
    private static final String[] TIMES = {"09:00", "09:30", "10:00", "10:30", "11:00", "11:30", "14:00", "14:30", "15:00"};
    /** Times already full (drawn crossed out), so the grid looks like a real day. */
    private static final int[] FULL = {2, 7};
    private static final int PHASE_MS = 2200;

    // the card is white in light and dark mode (it sits on the coloured half), so its text colours are fixed
    private static final Color INK = new Color(0x1D1D1F), SUB = new Color(0x6C6C70), LINE = new Color(0xE5E5EA),
            TILE = new Color(0xF2F2F7), OK = new Color(0x248A3D), OK_BG = new Color(0xE4F6E8), FREE = new Color(0x34C759);

    private final long start = System.currentTimeMillis();
    private long clock;
    private final Timer tick = new Timer(16, e -> {
        clock = System.currentTimeMillis() - start;
        repaint();
    });

    BookingDemo() {
        setOpaque(false);
        setFocusable(false);
    }

    @Override public void addNotify() {
        super.addNotify();
        if (!Motion.reduced()) tick.start();
    }

    @Override public void removeNotify() {
        tick.stop();
        super.removeNotify();
    }

    /** For the screenshots of the report: the demo at this moment (ms from the start). */
    void showAt(long ms) {
        tick.stop();
        clock = ms;
        repaint();
    }

    private static double clamp(double x) { return Math.max(0, Math.min(1, x)); }

    private static double ease(double x) {
        x = clamp(x);
        return x * x * (3 - 2 * x);
    }

    /** A soft overshoot, for things that pop in. */
    private static double pop(double x) {
        x = clamp(x);
        double c = 1.6;
        return 1 + (c + 1) * Math.pow(x - 1, 3) + c * Math.pow(x - 1, 2);
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        boolean ltr = getComponentOrientation().isLeftToRight();
        int w = getWidth(), h = getHeight();

        long t = Motion.reduced() ? 3 * PHASE_MS + PHASE_MS * 7 / 10 : clock;
        int step = (int) (t / PHASE_MS), phase = step % 4, round = step / 4;
        double u = (t % PHASE_MS) / (double) PHASE_MS;
        int chosen = round % SERVICES.length;
        Svc s = SERVICES[chosen];

        int cw = (int) Math.min(w * 0.86, 460), ch = (int) (cw * 0.74);
        if (ch > h * 0.88) {
            ch = (int) (h * 0.88);
            cw = (int) (ch / 0.74);
        }
        int x0 = (w - cw) / 2;
        int y0 = (int) Math.round((h - ch) / 2.0 + Math.sin(t / 1400.0) * 3);   // floats gently
        Depth.shadow(g2, x0, y0, cw, ch, 26, 22);
        g2.setColor(Color.WHITE);
        g2.fill(new RoundRectangle2D.Double(x0, y0, cw, ch, 26, 26));

        int pad = Math.max(20, cw / 20);
        // the four steps, filling as the demo goes
        int gap = 6, bw = (cw - 2 * pad - 3 * gap) / 4;
        for (int i = 0; i < 4; i++) {
            int bx = x0 + mirror(pad + i * (bw + gap), bw, cw, ltr);
            g2.setColor(LINE);
            g2.fillRoundRect(bx, y0 + pad, bw, 4, 4, 4);
            double fill = clamp(phase + Math.min(1, u / 0.6) - i);
            if (fill > 0) {
                g2.setColor(Theme.PRIMARY);
                int fw = (int) Math.round(bw * fill);
                g2.fillRoundRect(ltr ? bx : bx + bw - fw, y0 + pad, fw, 4, 4, 4);
            }
        }

        // the step's content slides in from the reading side and leaves towards the other
        int top = pad + 26;
        double enter = ease(u / 0.14), leave = Motion.reduced() ? 0 : ease((u - 0.86) / 0.14);
        double dx = (ltr ? 1 : -1) * (36 * (1 - enter) - 36 * leave);
        float alpha = (float) clamp(enter * (1 - leave));
        if (alpha > 0.01) {
            Graphics2D c = (Graphics2D) g2.create();
            c.clip(new RoundRectangle2D.Double(x0, y0, cw, ch, 26, 26));
            c.translate(x0 + dx, y0 + top);
            c.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            int area = ch - top - pad;
            switch (phase) {
                case 0 -> services(c, chosen, u, cw, area, pad, ltr);
                case 1 -> days(c, s, u, cw, pad, ltr);
                case 2 -> times(c, s, u, cw, pad, ltr);
                default -> confirmed(c, s, round, u, cw, pad);
            }
            c.dispose();
        }
        g2.dispose();
    }

    // ---------------------------------------------------------------- the four steps

    private void services(Graphics2D g, int chosen, double u, int cw, int area, int pad, boolean ltr) {
        title(g, I18n.t("Quel service ?"), pad, cw, ltr);
        double sel = ease((u - 0.45) / 0.14);
        int gap = 10, tw = (cw - 2 * pad - gap) / 2, top = 44;
        int th = Math.min(92, (area - top - gap) / 2);
        for (int i = 0; i < 4; i++) {
            int tx = mirror(pad + (i % 2) * (tw + gap), tw, cw, ltr), ty = top + (i / 2) * (th + gap);
            boolean on = i == chosen;
            g.setColor(TILE);
            g.fillRoundRect(tx, ty, tw, th, 16, 16);
            if (on && sel > 0) {
                g.setColor(tint((int) (34 * sel)));
                g.fillRoundRect(tx, ty, tw, th, 16, 16);
                g.setColor(withAlpha(Theme.PRIMARY, (int) (255 * sel)));
                g.setStroke(new BasicStroke(2f));
                g.drawRoundRect(tx + 1, ty + 1, tw - 2, th - 2, 16, 16);
                g.setStroke(new BasicStroke(1f));
                int d = 18, cx = ltr ? tx + tw - d - 10 : tx + 10, cy = ty + 10;      // the tick in the corner
                double k = pop((u - 0.47) / 0.16);
                if (k > 0) check(g, cx + d / 2.0, cy + d / 2.0, d * k, Theme.PRIMARY, 1);
            }
            int ic = 30, ix = ltr ? tx + 12 : tx + tw - 12 - ic;
            g.setColor(tint(30));
            g.fillOval(ix, ty + 12, ic, ic);
            javax.swing.Icon si = ServiceIcon.forName(SERVICES[i].key(), 16, Theme.PRIMARY);
            si.paintIcon(this, g, ix + (ic - si.getIconWidth()) / 2, ty + 12 + (ic - si.getIconHeight()) / 2);
            String name = I18n.t(SERVICES[i].key());
            Font f = fit(g, name, Font.BOLD, 14, 11, tw - 24);
            g.setFont(f);
            g.setColor(INK);
            String shown = ellipsize(g.getFontMetrics(), name, tw - 24);
            int nw = g.getFontMetrics().stringWidth(shown);
            g.drawString(shown, ltr ? tx + 12 : tx + tw - 12 - nw, ty + th - 14);
            if (on) ripple(g, tx + tw / 2.0, ty + th / 2.0, u);
        }
    }

    private void days(Graphics2D g, Svc s, double u, int cw, int pad, boolean ltr) {
        title(g, I18n.t("Quel jour ?"), pad, cw, ltr);
        LocalDate today = LocalDate.now();
        String month = today.plusDays(s.day()).format(DateTimeFormatter.ofPattern("MMMM yyyy", I18n.locale()));
        sub(g, I18n.t(s.key()) + "  ·  " + month, pad, 46, cw, ltr);
        double sel = ease((u - 0.45) / 0.14);
        int cell = (cw - 2 * pad) / 7, top = 66;
        for (int i = 0; i < 7; i++) {
            LocalDate d = today.plusDays(i);
            int cx = mirror(pad + i * cell, cell, cw, ltr);
            double mid = cx + cell / 2.0;
            String name = d.format(DateTimeFormatter.ofPattern("EEE", I18n.locale())).replace(".", "");
            g.setFont(fit(g, name, Font.PLAIN, 12, 9, cell - 4));
            g.setColor(SUB);
            centre(g, name, mid, top + 14);
            boolean on = i == s.day();
            double r = 20;
            if (on && sel > 0) {
                double k = pop((u - 0.45) / 0.18) * r;
                g.setColor(Theme.PRIMARY);
                g.fill(new Ellipse2D.Double(mid - k, top + 44 - k, 2 * k, 2 * k));
            }
            g.setFont(Theme.font(Font.BOLD, 19));
            g.setColor(on && sel > 0.5 ? Color.WHITE : INK);
            centre(g, String.valueOf(d.getDayOfMonth()), mid, top + 51);
            // free places under the day (none on the weekend)
            boolean weekend = d.getDayOfWeek() == java.time.DayOfWeek.FRIDAY || d.getDayOfWeek() == java.time.DayOfWeek.SATURDAY;
            g.setColor(weekend ? LINE : FREE);
            g.fillOval((int) mid - 3, top + 74, 6, 6);
            if (on) ripple(g, mid, top + 44, u);
        }
        g.setColor(FREE);
        int ly = top + 112;
        g.fillOval(ltr ? pad : cw - pad - 8, ly - 7, 8, 8);
        g.setFont(Theme.font(Font.PLAIN, 13));
        g.setColor(SUB);
        text(g, I18n.t("Places libres"), pad + 16, ly, cw, ltr);
    }

    private void times(Graphics2D g, Svc s, double u, int cw, int pad, boolean ltr) {
        title(g, I18n.t("Quelle heure ?"), pad, cw, ltr);
        String day = LocalDate.now().plusDays(s.day()).format(DateTimeFormatter.ofPattern("EEEE d MMMM", I18n.locale()));
        sub(g, I18n.t(s.key()) + "  ·  " + day, pad, 46, cw, ltr);
        double sel = ease((u - 0.45) / 0.14);
        int gap = 10, chw = (cw - 2 * pad - 2 * gap) / 3, chh = 38, top = 66;
        for (int i = 0; i < TIMES.length; i++) {
            int cx = mirror(pad + (i % 3) * (chw + gap), chw, cw, ltr), cy = top + (i / 3) * (chh + gap);
            boolean full = isFull(i), on = i == s.time();
            g.setColor(on && sel > 0 ? mix(TILE, Theme.PRIMARY, sel) : TILE);
            g.fillRoundRect(cx, cy, chw, chh, 12, 12);
            g.setFont(Theme.font(Font.BOLD, 15));
            g.setColor(full ? new Color(0xAEAEB2) : on && sel > 0.5 ? Color.WHITE : INK);
            centre(g, TIMES[i], cx + chw / 2.0, cy + chh / 2 + 5);
            if (full) {
                g.setColor(new Color(0xAEAEB2));
                int tw = g.getFontMetrics().stringWidth(TIMES[i]);
                g.drawLine(cx + chw / 2 - tw / 2 - 2, cy + chh / 2, cx + chw / 2 + tw / 2 + 2, cy + chh / 2);
            }
            if (on) ripple(g, cx + chw / 2.0, cy + chh / 2.0, u);
        }
    }

    private void confirmed(Graphics2D g, Svc s, int round, double u, int cw, int pad) {
        double mid = cw / 2.0;
        double k = pop(u / 0.22);
        if (k > 0) {
            double d = 66 * k;
            g.setColor(OK_BG);
            g.fill(new Ellipse2D.Double(mid - d / 2 - 8 * k, 6 - 8 * k + (66 - d) / 2, d + 16 * k, d + 16 * k));
            check(g, mid, 6 + 33, d, OK, ease((u - 0.12) / 0.22));
        }
        double show = ease((u - 0.18) / 0.2);
        Graphics2D t = (Graphics2D) g.create();
        t.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) show * ((AlphaComposite) g.getComposite()).getAlpha()));
        t.translate(0, 10 * (1 - show));
        t.setFont(Theme.font(Font.BOLD, 21));
        t.setColor(INK);
        centre(t, I18n.t("Rendez-vous confirmé"), mid, 112);
        String when = LocalDate.now().plusDays(s.day()).format(DateTimeFormatter.ofPattern("EEE d MMM", I18n.locale()));
        String line = I18n.t(s.key()) + "  ·  " + when + "  ·  " + TIMES[s.time()];
        t.setFont(fit(t, line, Font.PLAIN, 14, 11, cw - 2 * pad));
        t.setColor(SUB);
        centre(t, line, mid, 138);
        String ref = String.format("RDV-%d-%04d", LocalDate.now().getYear(), 142 + round);
        t.setFont(Theme.font(Font.BOLD, 13));
        FontMetrics fm = t.getFontMetrics();
        int rw = fm.stringWidth(ref) + 26, rh = fm.getHeight() + 10;
        t.setColor(tint(26));
        t.fillRoundRect((int) (mid - rw / 2.0), 156, rw, rh, rh, rh);
        t.setColor(Theme.PRIMARY_TEXT);
        centre(t, ref, mid, 156 + (rh + fm.getAscent() - fm.getDescent()) / 2);
        t.dispose();
    }

    // ---------------------------------------------------------------- drawing helpers

    private static boolean isFull(int time) {
        for (int f : FULL) if (f == time) return true;
        return false;
    }

    /** The finger's touch: a ring that grows and fades where the choice is made. */
    private static void ripple(Graphics2D g, double x, double y, double u) {
        double k = (u - 0.42) / 0.34;
        if (k <= 0 || k >= 1) return;
        double r = 8 + 34 * ease(k);
        g.setColor(withAlpha(Theme.PRIMARY, (int) (90 * (1 - k))));
        g.fill(new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r));
    }

    /** A filled circle of diameter {@code d} with a white tick drawn up to {@code progress}. */
    private static void check(Graphics2D g, double cx, double cy, double d, Color fill, double progress) {
        g.setColor(fill);
        g.fill(new Ellipse2D.Double(cx - d / 2, cy - d / 2, d, d));
        if (progress <= 0) return;
        double s = d / 2.6;
        double[][] p = {{cx - s * 0.55, cy + s * 0.02}, {cx - s * 0.12, cy + s * 0.45}, {cx + s * 0.62, cy - s * 0.42}};
        double first = Math.hypot(p[1][0] - p[0][0], p[1][1] - p[0][1]), second = Math.hypot(p[2][0] - p[1][0], p[2][1] - p[1][1]);
        double len = (first + second) * Math.min(1, progress);
        Path2D path = new Path2D.Double();
        path.moveTo(p[0][0], p[0][1]);
        if (len <= first) {
            double f = len / first;
            path.lineTo(p[0][0] + (p[1][0] - p[0][0]) * f, p[0][1] + (p[1][1] - p[0][1]) * f);
        } else {
            path.lineTo(p[1][0], p[1][1]);
            double f = (len - first) / second;
            path.lineTo(p[1][0] + (p[2][0] - p[1][0]) * f, p[1][1] + (p[2][1] - p[1][1]) * f);
        }
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke((float) Math.max(2, d / 11), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(path);
        g.setStroke(new BasicStroke(1f));
    }

    private static void title(Graphics2D g, String s, int pad, int cw, boolean ltr) {
        g.setFont(fit(g, s, Font.BOLD, 20, 15, cw - 2 * pad));
        g.setColor(INK);
        text(g, s, pad, 20, cw, ltr);
    }

    private static void sub(Graphics2D g, String s, int pad, int base, int cw, boolean ltr) {
        g.setFont(fit(g, s, Font.PLAIN, 13, 10, cw - 2 * pad));
        g.setColor(SUB);
        text(g, s, pad, base, cw, ltr);
    }

    /** Text starting {@code x} from the reading side (from the right in Arabic). */
    private static void text(Graphics2D g, String s, int x, int base, int cw, boolean ltr) {
        g.drawString(s, ltr ? x : cw - x - g.getFontMetrics().stringWidth(s), base);
    }

    private static void centre(Graphics2D g, String s, double mid, int base) {
        g.drawString(s, (float) (mid - g.getFontMetrics().stringWidth(s) / 2.0), base);
    }

    /** A box's x on the reading side: the same place counted from the right in Arabic. */
    private static int mirror(int x, int width, int cw, boolean ltr) { return ltr ? x : cw - x - width; }

    /** The largest font from {@code max} down to {@code min} that fits the width. */
    private static Font fit(Graphics2D g, String s, int style, int max, int min, int width) {
        for (int size = max; size > min; size--) {
            Font f = Theme.font(style, size);
            if (g.getFontMetrics(f).stringWidth(s) <= width) return f;
        }
        return Theme.font(style, min);
    }

    private static String ellipsize(FontMetrics fm, String s, int width) {
        if (fm.stringWidth(s) <= width) return s;
        while (s.length() > 1 && fm.stringWidth(s + "…") > width) s = s.substring(0, s.length() - 1);
        return s.trim() + "…";
    }

    private static Color tint(int alpha) { return withAlpha(Theme.PRIMARY, alpha); }

    private static Color withAlpha(Color c, int a) { return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, a))); }

    private static Color mix(Color a, Color b, double f) {
        f = clamp(f);
        return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * f), (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * f),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * f));
    }
}
