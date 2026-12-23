package ui.manager;

import model.Availability;
import ui.common.I18n;
import ui.common.Theme;

import javax.swing.JButton;
import javax.swing.JPanel;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * The week as a calendar: one column per day (Sunday to Saturday), hours from top to bottom. Each
 * window is a block placed at its real time and as tall as it lasts, coloured by how full it is:
 * white with an accent edge = places free, green = half full or more, amber = full, red = blocked. Today is marked, a
 * line shows the current time, and clicking an empty hour of a coming day proposes a window there.
 *
 * The blocks are real buttons (Tab, Space/Enter, screen readers); the grid around them is drawn.
 * In Arabic the days run from right to left and the hours are on the right.
 */
public class WeekTimeline extends JPanel {

    /** What the screen does when the user clicks. */
    public interface Listener {
        void slotClicked(Availability w, Component block);
        void emptyClicked(LocalDate day, LocalTime start);
    }

    private static final int GUTTER = 58;                    // hour labels
    private static final int HEAD = 66;                      // day names
    private static final int HOUR_H = 58;                    // height of one hour
    private static final int DAYS = 7;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final Listener listener;
    private LocalDate weekStart = LocalDate.now();
    private List<Availability> windows = List.of();
    private ToIntFunction<Availability> booked = w -> 0;
    private int firstHour = 8, lastHour = 18;
    private java.util.Map<LocalDate, String> closed = java.util.Map.of();   // day -> reason (closure or holiday)
    private LocalDate hoverDay;                              // the empty hour under the mouse
    private int hoverHour = -1;

    public WeekTimeline(Listener listener) {
        super(null);
        this.listener = listener;
        setOpaque(false);
        MouseAdapter mouse = new MouseAdapter() {
            @Override public void mouseMoved(MouseEvent e) { updateHover(e.getPoint()); }
            @Override public void mouseExited(MouseEvent e) { updateHover(null); }
            @Override public void mouseClicked(MouseEvent e) {
                if (hoverDay != null && hoverHour >= 0) listener.emptyClicked(hoverDay, LocalTime.of(hoverHour, 0));
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    /** Days of the shown week when the service is closed (its closures and the public holidays), with the reason. */
    public void setClosedDays(java.util.Map<LocalDate, String> days) {
        this.closed = days == null ? java.util.Map.of() : days;
        repaint();
    }

    /** Shows a week: its windows, and how many appointments each one holds. */
    public void setWeek(LocalDate weekStart, List<Availability> windows, ToIntFunction<Availability> booked) {
        this.weekStart = weekStart;
        this.windows = windows;
        this.booked = booked;
        // hours shown: 08:00-18:00, widened to fit every window of the week
        firstHour = 8;
        lastHour = 18;
        for (Availability w : windows) {
            firstHour = Math.min(firstHour, w.startTime().getHour());
            int end = w.endTime().getHour() + (w.endTime().getMinute() > 0 ? 1 : 0);
            lastHour = Math.max(lastHour, Math.min(24, end));
        }
        removeAll();
        for (Availability w : windows) add(new Block(w));
        hoverDay = null;
        revalidate();
        repaint();
    }

    // =====================================================================
    // Geometry
    // =====================================================================
    private boolean ltr() { return getComponentOrientation().isLeftToRight(); }

    private double colW() { return (getWidth() - GUTTER) / (double) DAYS; }

    /** Left edge of day column {@code i} (0 = Sunday); in Arabic Sunday is the rightmost column. */
    private int colX(int i) {
        double w = colW();
        return ltr() ? (int) Math.round(GUTTER + i * w) : (int) Math.round(getWidth() - GUTTER - (i + 1) * w);
    }

    private int colWidth(int i) { return (int) Math.round(colX(i) + colW()) - colX(i); }

    private int yOf(LocalTime t) {
        double hours = t.toSecondOfDay() / 3600.0 - firstHour;
        return (int) Math.round(HEAD + hours * HOUR_H);
    }

    private int dayIndex(LocalDate d) { return (int) (d.toEpochDay() - weekStart.toEpochDay()); }

    @Override public Dimension getPreferredSize() {
        return new Dimension(760, HEAD + (lastHour - firstHour) * HOUR_H + 10);
    }

    @Override public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    @Override public void doLayout() {
        for (Component c : getComponents()) {
            if (!(c instanceof Block b)) continue;
            int i = dayIndex(b.w.slotDate());
            int y1 = yOf(b.w.startTime()) + 2, y2 = yOf(b.w.endTime().equals(LocalTime.MIDNIGHT) ? LocalTime.MAX : b.w.endTime()) - 2;
            b.setBounds(colX(i) + 4, y1, colWidth(i) - 8, Math.max(22, y2 - y1));
        }
    }

    // =====================================================================
    // Hover on an empty hour
    // =====================================================================
    private void updateHover(Point p) {
        LocalDate day = null;
        int hour = -1;
        if (p != null && p.y > HEAD) {
            for (int i = 0; i < DAYS; i++) {
                if (p.x >= colX(i) && p.x < colX(i) + colWidth(i)) day = weekStart.plusDays(i);
            }
            hour = firstHour + (p.y - HEAD) / HOUR_H;
            if (hour >= lastHour) day = null;
        }
        if (day != null && (day.isBefore(LocalDate.now()) || covered(day, hour) || closed.containsKey(day))) day = null;
        if (day == null) hour = -1;
        if (!java.util.Objects.equals(day, hoverDay) || hour != hoverHour) {
            hoverDay = day;
            hoverHour = hour;
            setCursor(day != null ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
            setToolTipText(day != null ? I18n.t("Créer un créneau ici") : null);
            repaint();
        }
    }

    /** True when a window already covers part of that hour. */
    private boolean covered(LocalDate day, int hour) {
        LocalTime from = LocalTime.of(hour, 0);
        LocalTime to = hour == 23 ? LocalTime.MAX : LocalTime.of(hour + 1, 0);
        for (Availability w : windows) {
            if (w.slotDate().equals(day) && w.startTime().isBefore(to) && w.endTime().isAfter(from)) return true;
        }
        return false;
    }

    // =====================================================================
    // Drawing the grid
    // =====================================================================
    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int h = getHeight();
        LocalDate today = LocalDate.now();
        int bottom = HEAD + (lastHour - firstHour) * HOUR_H;

        for (int i = 0; i < DAYS; i++) {
            LocalDate day = weekStart.plusDays(i);
            int x = colX(i), w = colWidth(i);
            boolean past = day.isBefore(today), isToday = day.equals(today);

            // column background: past days greyed, today tinted
            if (past) {
                g2.setColor(Theme.SOFT);
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.45f));
                g2.fillRect(x, HEAD, w, bottom - HEAD);
                g2.setComposite(AlphaComposite.SrcOver);
            } else if (isToday) {
                g2.setColor(Theme.HIGHLIGHT);
                g2.fillRect(x, HEAD, w, bottom - HEAD);
            }

            // day header: short name, then the date (today in a filled circle)
            String name = day.format(I18n.date("EEE")).replace(".", "");
            name = Character.toUpperCase(name.charAt(0)) + name.substring(1);
            g2.setFont(Theme.font(Font.BOLD, 12));
            g2.setColor(isToday ? Theme.ACCENT : past ? Theme.MUTED : Theme.DARK);
            centered(g2, name, x + w / 2, 22);
            String num = String.valueOf(day.getDayOfMonth());
            g2.setFont(Theme.font(Font.BOLD, 17));
            if (isToday) {
                g2.setColor(Theme.PRIMARY);
                g2.fillOval(x + w / 2 - 16, 30, 32, 32);
                g2.setColor(Color.WHITE);
            } else {
                g2.setColor(past ? Theme.MUTED : Theme.DARK);
            }
            centered(g2, num, x + w / 2, 52);

            // a closed day: hatched, with its reason (students cannot book it)
            String reason = closed.get(day);
            if (reason != null) {
                g2.setColor(Theme.ERROR_BG);
                g2.fillRect(x, HEAD, w, bottom - HEAD);
                g2.setColor(new Color(Theme.ERROR.getRed(), Theme.ERROR.getGreen(), Theme.ERROR.getBlue(), 40));
                java.awt.Shape clip = g2.getClip();
                g2.clipRect(x, HEAD, w, bottom - HEAD);
                for (int k = -(bottom - HEAD); k < w; k += 14) g2.drawLine(x + k, bottom, x + k + (bottom - HEAD), HEAD);
                g2.setClip(clip);
                g2.setColor(Theme.ERROR);
                g2.setFont(Theme.font(Font.BOLD, 12));
                centered(g2, I18n.t("Fermé"), x + w / 2, HEAD + 26);
                g2.setFont(Theme.font(Font.PLAIN, 11));
                String r = reason;
                FontMetrics rf = g2.getFontMetrics();
                while (r.length() > 1 && rf.stringWidth(r) > w - 12) r = r.substring(0, r.length() - 2) + "…";
                centered(g2, r, x + w / 2, HEAD + 42);
            } else if (!past && windows.stream().noneMatch(a -> a.slotDate().equals(day))) {
                g2.setFont(Theme.font(Font.PLAIN, 12));
                g2.setColor(Theme.MUTED);
                centered(g2, I18n.t("Aucun créneau"), x + w / 2, HEAD + (bottom - HEAD) / 2);
            }
        }

        // hour lines and labels
        g2.setFont(Theme.font(Font.PLAIN, 11));
        FontMetrics fm = g2.getFontMetrics();
        int gridLeft = ltr() ? GUTTER : 0, gridRight = ltr() ? getWidth() : getWidth() - GUTTER;
        for (int hr = firstHour; hr <= lastHour; hr++) {
            int y = HEAD + (hr - firstHour) * HOUR_H;
            g2.setColor(Theme.BORDER);
            g2.drawLine(gridLeft, y, gridRight, y);
            if (hr < lastHour) {
                g2.setColor(Theme.MUTED);
                String t = String.format("%02d:00", hr);
                int tx = ltr() ? GUTTER - 10 - fm.stringWidth(t) : getWidth() - GUTTER + 10;
                g2.drawString(t, tx, y + fm.getAscent() + 2);
            }
        }
        // day separators
        g2.setColor(Theme.BORDER);
        for (int k = 0; k <= DAYS; k++) {
            int x = (int) Math.round(gridLeft + k * colW());
            g2.drawLine(x, HEAD - 6, x, bottom);
        }

        // dashed "+ 10:00" block under the mouse
        if (hoverDay != null && hoverHour >= 0) {
            int i = dayIndex(hoverDay);
            int x = colX(i) + 4, w = colWidth(i) - 8;
            int y = HEAD + (hoverHour - firstHour) * HOUR_H + 2;
            g2.setColor(Theme.ACCENT);
            g2.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{4f, 3f}, 0f));
            g2.draw(new RoundRectangle2D.Float(x, y, w, HOUR_H - 4, 10, 10));
            g2.setFont(Theme.font(Font.BOLD, 12));
            centered(g2, "+ " + String.format("%02d:00", hoverHour), x + w / 2, y + HOUR_H / 2 + 2);
        }

        // current time, on today's column
        LocalTime now = LocalTime.now();
        int ti = dayIndex(today);
        if (ti >= 0 && ti < DAYS && now.getHour() >= firstHour && now.getHour() < lastHour) {
            int y = yOf(now);
            int x = colX(ti), w = colWidth(ti);
            g2.setColor(Theme.ERROR);
            g2.setStroke(new BasicStroke(2f));
            g2.drawLine(x, y, x + w, y);
            g2.fillOval(ltr() ? x - 4 : x + w - 4, y - 4, 8, 8);
        }
        g2.dispose();
    }

    private static void centered(Graphics2D g2, String s, int cx, int baseline) {
        FontMetrics fm = g2.getFontMetrics();
        g2.drawString(s, cx - fm.stringWidth(s) / 2, baseline);
    }

    // =====================================================================
    // One window
    // =====================================================================
    /** Colours of a window by state. */
    private record Look(Color fill, Color line, Color text, String state) {}

    private Look look(Availability w, int n) {
        if (w.blocked()) return new Look(Theme.ERROR_BG, Theme.ERROR, Theme.ERROR, I18n.t("Bloqué"));
        if (n >= w.capacity()) return new Look(Theme.WARNING_BG, Theme.WARNING, Theme.WARNING, I18n.t("Complet"));
        if (n * 2 >= w.capacity() && n > 0) return new Look(Theme.SUCCESS_BG, Theme.SUCCESS, Theme.SUCCESS, I18n.t("Se remplit"));
        return new Look(Theme.SURFACE, Theme.ACCENT, Theme.PRIMARY_TEXT, I18n.t("Places libres"));
    }

    private final class Block extends JButton {
        final Availability w;

        Block(Availability w) {
            this.w = w;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            int n = booked.applyAsInt(w);
            String time = w.startTime().format(TIME) + "–" + w.endTime().format(TIME);
            String text = time + ", " + look(w, n).state() + ", " + I18n.f("{0} sur {1} réservés", n, w.capacity());
            setToolTipText("<html><b>" + time + "</b><br>" + look(w, n).state() + " · " + I18n.f("{0} sur {1} réservés", n, w.capacity())
                    + "<br>" + I18n.t("Cliquez pour bloquer, rouvrir ou supprimer ce créneau") + "</html>");
            getAccessibleContext().setAccessibleName(w.slotDate().format(I18n.date("EEEE d MMMM")) + ", " + text);
            getModel().addChangeListener(e -> repaint());
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
            addActionListener(e -> listener.slotClicked(w, this));
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int n = booked.applyAsInt(w);
            Look look = look(w, n);
            boolean past = w.slotDate().isBefore(LocalDate.now());
            if (past) g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.55f));
            int width = getWidth(), height = getHeight();
            boolean active = isFocusOwner() || getModel().isRollover();

            g2.setColor(look.fill());
            g2.fill(new RoundRectangle2D.Float(0, 0, width - 1, height - 1, 10, 10));
            g2.setColor(Theme.BORDER);                       // thin outline, so a white block shows on any column
            g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, width - 2, height - 2, 10, 10));
            // a strong edge on the side where the day starts, like a calendar event
            g2.setColor(look.line());
            g2.fill(new RoundRectangle2D.Float(ltr() ? 0 : width - 5, 0, 5, height - 1, 6, 6));
            if (w.blocked()) {
                g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{4f, 3f}, 0f));
                g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, width - 2, height - 2, 10, 10));
            }
            if (active) {
                g2.setStroke(new BasicStroke(2f));
                g2.draw(new RoundRectangle2D.Float(1, 1, width - 3, height - 3, 10, 10));
            }

            // texts (one line when the block is short)
            int pad = 11;
            String time = w.startTime().format(TIME) + "–" + w.endTime().format(TIME);
            String count = n + " / " + w.capacity();
            g2.setColor(look.text());
            if (height < 44) {
                g2.setFont(Theme.font(Font.BOLD, 11));
                text(g2, time + "  ·  " + count, pad, height / 2 + 4, width);
            } else {
                g2.setFont(Theme.font(Font.BOLD, 12));
                text(g2, time, pad, 18, width);
                g2.setFont(Theme.font(Font.PLAIN, 11));
                text(g2, look.state(), pad, 33, width);
                if (height >= 64) {
                    g2.setFont(Theme.font(Font.BOLD, 11));
                    text(g2, I18n.f("{0} sur {1} réservés", n, w.capacity()), pad, 48, width);   // "0 / 6" alone read as "0 free"
                }
                // capacity bar along the bottom
                if (height >= 52 && w.capacity() > 0) {
                    int bw = width - 2 * pad, by = height - 12;
                    g2.setColor(new Color(look.line().getRed(), look.line().getGreen(), look.line().getBlue(), 50));
                    g2.fill(new RoundRectangle2D.Float(pad, by, bw, 5, 5, 5));
                    int filled = (int) Math.round(bw * Math.min(1.0, n / (double) w.capacity()));
                    if (filled > 0) {
                        g2.setColor(look.line());
                        g2.fill(new RoundRectangle2D.Float(ltr() ? pad : pad + bw - filled, by, filled, 5, 5, 5));
                    }
                }
            }
            g2.dispose();
        }

        /** Draws a line of text from the start side (left, or right in Arabic), cut with "…" if too long. */
        private void text(Graphics2D g2, String s, int pad, int baseline, int width) {
            FontMetrics fm = g2.getFontMetrics();
            int room = width - 2 * pad;
            if (fm.stringWidth(s) > room) {
                while (s.length() > 1 && fm.stringWidth(s + "…") > room) s = s.substring(0, s.length() - 1);
                s = s + "…";
            }
            int x = ltr() ? pad : width - pad - fm.stringWidth(s);
            g2.drawString(s, x, baseline);
        }
    }
}
