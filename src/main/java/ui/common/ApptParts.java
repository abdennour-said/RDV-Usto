package ui.common;

import model.AppointmentStatus;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * The pieces of an appointment's page, shared by the student's window and the manager's page:
 * a calendar page for the day, a white pill (status, "Dans 2 jours"), the progress of the request
 * (sent → confirmed → finished), small line icons, and text helpers that wrap Arabic correctly.
 */
public final class ApptParts {
    private ApptParts() {}

    /** "Aujourd'hui", "Demain", "Dans 3 jours", "Hier", "Il y a 5 jours". */
    public static String relative(LocalDate date) {
        long days = ChronoUnit.DAYS.between(LocalDate.now(), date);
        if (days == 0) return I18n.t("Aujourd'hui");
        if (days == 1) return I18n.t("Demain");
        if (days == -1) return I18n.t("Hier");
        if (days > 1) return I18n.f("Dans {0} jours", days);
        return I18n.f("Il y a {0} jours", -days);
    }

    /** A small white calendar page: the month on a coloured band, the day number big. */
    public static final class DayPage extends JPanel {  // a JPanel: it has a spoken name
        { setOpaque(false); }
        private final String month, num;

        public DayPage(LocalDate d) {
            month = d.format(I18n.date("MMM")).replace(".", "").toUpperCase(I18n.locale());
            num = String.valueOf(d.getDayOfMonth());
            setPreferredSize(new Dimension(60, 64));
            getAccessibleContext().setAccessibleName(d.toString());
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth() - 1, h = getHeight() - 3;
            g2.setColor(new Color(0, 0, 0, 40));
            g2.fill(new RoundRectangle2D.Float(0, 3, w, h, 14, 14));
            RoundRectangle2D card = new RoundRectangle2D.Float(0, 0, w, h, 14, 14);
            g2.setColor(Color.WHITE);
            g2.fill(card);
            g2.clip(card);
            g2.setColor(Theme.PEACH);
            g2.fillRect(0, 0, w, 20);
            g2.setClip(null);
            g2.setFont(Theme.font(Font.BOLD, 10));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Theme.PRIMARY_TEXT);
            g2.drawString(month, (w - fm.stringWidth(month)) / 2, 14);
            g2.setFont(Theme.font(Font.BOLD, 24));
            fm = g2.getFontMetrics();
            g2.setColor(new Color(0x1C1C1E));
            g2.drawString(num, (w - fm.stringWidth(num)) / 2, 20 + (h - 20 + fm.getAscent() - fm.getDescent()) / 2);
            g2.dispose();
        }
    }

    /** A white pill on the header: the status (its own colour) or "Dans 2 jours" (accent). */
    public static final class Pill extends JPanel {  // a JPanel: it has a spoken name
        { setOpaque(false); }
        private final String text;
        private final Color dot;

        public Pill(String text, Color dot) {
            this.text = text;
            this.dot = dot;
            setFont(Theme.font(Font.BOLD, 12));
            FontMetrics fm = getFontMetrics(getFont());
            setPreferredSize(new Dimension(fm.stringWidth(text) + (dot != null ? 34 : 22), 26));
            setMaximumSize(getPreferredSize());
            getAccessibleContext().setAccessibleName(text);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean ltr = getComponentOrientation().isLeftToRight();
            g2.setColor(dot != null ? Color.WHITE : new Color(255, 255, 255, 46));
            g2.fillRoundRect(0, 0, w - 1, h - 1, h, h);
            FontMetrics fm = g2.getFontMetrics(getFont());
            g2.setFont(getFont());
            int tx;
            if (dot != null) {
                int dx = ltr ? 11 : w - 19;
                g2.setColor(dot);
                g2.fillOval(dx, (h - 8) / 2, 8, 8);
                tx = ltr ? 24 : w - 24 - fm.stringWidth(text);
                g2.setColor(dot);
            } else {
                tx = (w - fm.stringWidth(text)) / 2;
                g2.setColor(Color.WHITE);
            }
            g2.drawString(text, tx, (h + fm.getAscent() - fm.getDescent()) / 2);
            g2.dispose();
        }
    }

    public static Color fg(AppointmentStatus s) {
        return switch (s) {
            case CONFIRMED, DONE, IN_PROGRESS -> Theme.SUCCESS;
            case CANCELLED, ABSENT -> Theme.ERROR;
            default -> Theme.WARNING;
        };
    }

    public static final class Progress extends JPanel {  // a JPanel: it has a spoken name
        { setOpaque(false); }
        private final String[] names;
        private final int reached;                         // index of the last step reached
        private final boolean failed;                      // the last step is a "no" (cancelled, absent)

        public Progress(AppointmentStatus s) {
            switch (s) {
                case CANCELLED -> { names = new String[]{I18n.t("Demande envoyée"), I18n.t("Annulé")}; reached = 1; failed = true; }
                case ABSENT -> { names = new String[]{I18n.t("Demande envoyée"), I18n.t("Confirmé"), I18n.t("Absent")}; reached = 2; failed = true; }
                default -> {
                    names = new String[]{I18n.t("Demande envoyée"), I18n.t("Confirmé"),
                            s == AppointmentStatus.IN_PROGRESS ? I18n.t("En cours") : I18n.t("Terminé")};
                    reached = switch (s) { case PENDING -> 0; case CONFIRMED -> 1; default -> 2; };
                    failed = false;
                }
            }
            setPreferredSize(new Dimension(100, 50));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 50));
            getAccessibleContext().setAccessibleName(String.join(" → ", java.util.Arrays.copyOf(names, reached + 1)));
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int n = names.length, w = getWidth();
            boolean ltr = getComponentOrientation().isLeftToRight();
            int pad = 60, d = 22, cy = 12;
            g2.setFont(Theme.font(Font.BOLD, 12));
            FontMetrics fm = g2.getFontMetrics();
            int[] xs = new int[n];
            for (int i = 0; i < n; i++) {
                int x = pad + (int) Math.round((w - 2.0 * pad) * i / (n - 1));
                xs[i] = ltr ? x : w - x;
            }
            for (int i = 0; i < n - 1; i++) {                 // the lines between the dots
                boolean done = i < reached;
                g2.setColor(done ? (failed && i == reached - 1 ? Theme.ERROR : Theme.PRIMARY) : Theme.BORDER);
                g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                int a = xs[i] + (ltr ? d / 2 + 4 : -d / 2 - 4), b = xs[i + 1] + (ltr ? -d / 2 - 4 : d / 2 + 4);
                g2.drawLine(a, cy, b, cy);
            }
            for (int i = 0; i < n; i++) {
                boolean done = i <= reached, last = i == reached;
                Color c = failed && last ? Theme.ERROR : Theme.PRIMARY;
                if (done) {
                    if (last && !failed && reached < n - 1) {           // the current step: a ring around it
                        g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 50));
                        g2.fillOval(xs[i] - d / 2 - 4, cy - d / 2 - 4, d + 8, d + 8);
                    }
                    g2.setColor(c);
                    g2.fillOval(xs[i] - d / 2, cy - d / 2, d, d);
                    g2.setColor(Color.WHITE);
                    g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    if (failed && last) {                               // ×
                        g2.drawLine(xs[i] - 4, cy - 4, xs[i] + 4, cy + 4);
                        g2.drawLine(xs[i] + 4, cy - 4, xs[i] - 4, cy + 4);
                    } else {                                            // ✓
                        Path2D p = new Path2D.Float();
                        p.moveTo(xs[i] - 5, cy);
                        p.lineTo(xs[i] - 1.5, cy + 3.5);
                        p.lineTo(xs[i] + 5, cy - 3.5);
                        g2.draw(p);
                    }
                } else {
                    g2.setColor(Theme.SURFACE);
                    g2.fillOval(xs[i] - d / 2, cy - d / 2, d, d);
                    g2.setColor(Theme.BORDER);
                    g2.setStroke(new BasicStroke(2f));
                    g2.drawOval(xs[i] - d / 2 + 1, cy - d / 2 + 1, d - 2, d - 2);
                }
                g2.setColor(done ? (failed && last ? Theme.ERROR : Theme.DARK) : Theme.MUTED);
                String t = names[i];
                g2.drawString(t, xs[i] - fm.stringWidth(t) / 2, cy + d / 2 + 18);
            }
            g2.dispose();
        }
    }

    public static JComponent circled(Glyph icon) {
        icon.color = Theme.PRIMARY_TEXT;
        JLabel l = new JLabel(icon) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.PEACH);
                g2.fillOval(0, 0, getWidth() - 1, getHeight() - 1);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        l.setHorizontalAlignment(JLabel.CENTER);
        l.setPreferredSize(new Dimension(34, 34));
        JPanel box = new JPanel(new BorderLayout());
        box.setOpaque(false);
        box.add(l, BorderLayout.NORTH);
        return box;
    }

    public static final class Glyph implements Icon {
        public static final int PIN = 0, TAG = 1, BULB = 2, DOC = 3, CAL = 4, PERSON = 5, CLOCK = 6, CHECK = 7, CHART = 8;
        private final int kind;
        public Color color = Theme.PRIMARY_TEXT;

        public Glyph(int kind) { this.kind = kind; }

        @Override public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.translate(x, y);
            g2.setColor(color);
            g2.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            switch (kind) {
                case PIN -> {
                    Path2D p = new Path2D.Float();
                    p.moveTo(9, 17);
                    p.curveTo(4, 11.5, 3, 9.5, 3, 7.5);
                    p.curveTo(3, 4, 5.7, 1.5, 9, 1.5);
                    p.curveTo(12.3, 1.5, 15, 4, 15, 7.5);
                    p.curveTo(15, 9.5, 14, 11.5, 9, 17);
                    g2.draw(p);
                    g2.drawOval(7, 5, 4, 4);
                }
                case TAG -> {
                    Path2D p = new Path2D.Float();
                    p.moveTo(2, 2.5);
                    p.lineTo(9, 2.5);
                    p.lineTo(16, 9.5);
                    p.lineTo(9.5, 16);
                    p.lineTo(2, 9);
                    p.closePath();
                    g2.draw(p);
                    g2.fillOval(5, 5, 3, 3);
                }
                case BULB -> {
                    g2.drawOval(4, 1, 10, 10);
                    g2.drawLine(7, 13, 11, 13);
                    g2.drawLine(8, 16, 10, 16);
                    g2.drawLine(9, 4, 9, 7);
                }
                case DOC -> {
                    Path2D p = new Path2D.Float();
                    p.moveTo(4, 1.5);
                    p.lineTo(11, 1.5);
                    p.lineTo(15, 5.5);
                    p.lineTo(15, 16.5);
                    p.lineTo(4, 16.5);
                    p.closePath();
                    g2.draw(p);
                    g2.drawLine(7, 9, 12, 9);
                    g2.drawLine(7, 12, 12, 12);
                }
                case CAL -> {
                    g2.drawRoundRect(2, 3, 14, 13, 4, 4);
                    g2.drawLine(2, 7, 16, 7);
                    g2.drawLine(6, 1, 6, 4);
                    g2.drawLine(12, 1, 12, 4);
                    g2.drawLine(9, 9, 9, 14);
                    g2.drawLine(7, 11, 11, 11);
                }
                case PERSON -> {
                    g2.drawOval(6, 2, 6, 6);
                    g2.draw(new java.awt.geom.Arc2D.Float(2.5f, 10, 13, 12, 0, 180, java.awt.geom.Arc2D.OPEN));
                }
                case CLOCK -> {
                    g2.drawOval(2, 2, 14, 14);
                    g2.drawLine(9, 5, 9, 9);
                    g2.drawLine(9, 9, 12, 11);
                }
                case CHECK -> {
                    g2.drawOval(2, 2, 14, 14);
                    g2.drawPolyline(new int[]{6, 8, 12}, new int[]{9, 12, 6}, 3);
                }
                case CHART -> {
                    g2.drawLine(4, 15, 4, 10);
                    g2.drawLine(9, 15, 9, 4);
                    g2.drawLine(14, 15, 14, 7);
                }
                default -> { }
            }
            g2.dispose();
        }

        @Override public int getIconWidth() { return 18; }
        @Override public int getIconHeight() { return 18; }
    }

    public static JPanel column() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    /**
     * A text that wraps at {@code width} px. A read-only text area rather than an HTML label: Swing's HTML
     * measures Arabic wrongly and cuts the end of the line.
     */
    public static JComponent para(String text, Font f, Color c, int width) {
        javax.swing.JTextArea t = new javax.swing.JTextArea(text);
        t.setFont(f);
        t.setForeground(c);
        t.setOpaque(false);
        t.setEditable(false);
        t.setFocusable(false);
        t.setLineWrap(true);
        t.setWrapStyleWord(true);
        t.setBorder(null);
        t.setHighlighter(null);
        t.setComponentOrientation(I18n.orientation());
        t.setAlignmentX(Component.LEFT_ALIGNMENT);
        t.setSize(width, Short.MAX_VALUE);                    // the height of the lines at this width
        Dimension d = new Dimension(width, t.getPreferredSize().height);
        t.setPreferredSize(d);
        t.setMaximumSize(new Dimension(Integer.MAX_VALUE, d.height));
        return t;
    }

    public static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}
