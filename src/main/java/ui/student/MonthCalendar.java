package ui.student;

import ui.common.I18n;
import ui.common.Theme;

import javax.swing.JComponent;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * A month view: days with free slots are clickable, the others are grayed out. With the keyboard:
 * the arrows move from day to day (a week with up / down), Page préc. / Page suiv. change the month,
 * Entrée or Espace choose the day. A screen reader hears the day and whether it can be chosen.
 */
public class MonthCalendar extends JComponent {
    private static final int HEADER_H = 48, DOW_H = 30, ROW_H = 50, ROWS = 6, GAP = 6, ARROW_W = 44;
    /** Lun … Dim in French; the short day names of the language otherwise (Mon, الاثنين…). */
    private static String[] DOW() {
        if (I18n.language() == I18n.Language.FR) return new String[]{"Lun", "Mar", "Mer", "Jeu", "Ven", "Sam", "Dim"};
        String[] names = new String[7];
        for (int i = 0; i < 7; i++) {
            names[i] = java.time.DayOfWeek.of(i + 1).getDisplayName(java.time.format.TextStyle.SHORT, I18n.locale()).replace(".", "");
        }
        return names;
    }

    private final Consumer<LocalDate> onPick;
    private final Set<LocalDate> open = new HashSet<>();
    /** Closures and public holidays: drawn in the warning colour, their reason in the tooltip. */
    private final java.util.Map<LocalDate, String> closed = new java.util.HashMap<>();
    private YearMonth month = YearMonth.now();
    private YearMonth minMonth = YearMonth.now();
    private YearMonth maxMonth = YearMonth.now();
    private LocalDate selected;
    private LocalDate hover;
    private LocalDate cursor;                      // the day the keyboard is on

    public MonthCalendar(Consumer<LocalDate> onPick) {
        this.onPick = onPick;
        int h = HEADER_H + DOW_H + ROWS * ROW_H;
        setPreferredSize(new Dimension(440, h));
        setMinimumSize(new Dimension(300, h));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
        MouseAdapter m = new MouseAdapter() {
            @Override public void mouseMoved(MouseEvent e)   { updateHover(e.getX(), e.getY()); }
            @Override public void mouseExited(MouseEvent e)  { hover = null; setCursor(Cursor.getDefaultCursor()); repaint(); }
            @Override public void mousePressed(MouseEvent e) { press(e.getX(), e.getY()); }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
        installKeys();
        setToolTipText("");                         // tooltips per day (getToolTipText below)
    }

    // =====================================================================
    // Keyboard and screen reader
    // =====================================================================
    private void installKeys() {
        setFocusable(true);
        key("LEFT", () -> moveBy(rtl() ? 1 : -1));
        key("RIGHT", () -> moveBy(rtl() ? -1 : 1));
        key("UP", () -> moveBy(-7));
        key("DOWN", () -> moveBy(7));
        key("PAGE_UP", () -> moveMonth(-1));
        key("PAGE_DOWN", () -> moveMonth(1));
        key("HOME", () -> moveTo(firstOpen(month)));
        key("ENTER", this::chooseCursor);
        key("SPACE", this::chooseCursor);
        addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent e) {
                if (cursor == null || !YearMonth.from(cursor).equals(month)) cursor = selected != null && YearMonth.from(selected).equals(month) ? selected : firstOpen(month);
                announce();
                repaint();
            }
            @Override public void focusLost(java.awt.event.FocusEvent e) { repaint(); }
        });
    }

    private void key(String stroke, Runnable r) {
        getInputMap(WHEN_FOCUSED).put(javax.swing.KeyStroke.getKeyStroke(stroke), "cal" + stroke);
        getActionMap().put("cal" + stroke, new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { r.run(); }
        });
    }

    private LocalDate firstOpen(YearMonth m) {
        return open.stream().filter(d -> YearMonth.from(d).equals(m)).min(LocalDate::compareTo).orElse(m.atDay(1));
    }

    private void moveBy(int days) {
        moveTo((cursor == null ? firstOpen(month) : cursor).plusDays(days));
    }

    private void moveMonth(int delta) {
        YearMonth m = month.plusMonths(delta);
        if (m.isBefore(minMonth) || m.isAfter(maxMonth)) return;
        moveTo(firstOpen(m));
    }

    private void moveTo(LocalDate d) {
        YearMonth m = YearMonth.from(d);
        if (m.isBefore(minMonth) || m.isAfter(maxMonth)) return;   // stays inside the months that can be booked
        cursor = d;
        month = m;
        announce();
        repaint();
    }

    private void chooseCursor() {
        if (cursor != null && open.contains(cursor)) {
            selected = cursor;
            repaint();
            onPick.accept(cursor);
        } else {
            announce();
        }
    }

    /** What a screen reader says now: the day under the keyboard and whether it can be chosen. */
    private void announce() {
        if (cursor == null) return;
        String day = cursor.format(I18n.date("EEEE d MMMM yyyy"));
        String state = cursor.equals(selected) ? I18n.t("choisi") : open.contains(cursor) ? I18n.t("disponible") : I18n.t("pas de créneau");
        getAccessibleContext().setAccessibleName(day + ", " + state);
    }

    @Override public javax.accessibility.AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJComponent() {
                @Override public javax.accessibility.AccessibleRole getAccessibleRole() { return javax.accessibility.AccessibleRole.TABLE; }
            };
            accessibleContext.setAccessibleName(I18n.t("Calendrier des jours disponibles"));
            accessibleContext.setAccessibleDescription(I18n.t("Flèches pour changer de jour, Page précédente et Page suivante pour changer de mois, Entrée pour choisir."));
        }
        return accessibleContext;
    }

    /** Sets the days that can be chosen (and the current choice, or null). */
    public void setOpenDates(Collection<LocalDate> dates, LocalDate selected) {
        open.clear();
        open.addAll(dates);
        this.selected = selected;
        minMonth = YearMonth.now();
        if (dates.isEmpty()) {
            maxMonth = minMonth;
            month = minMonth;
        } else {
            maxMonth = YearMonth.from(Collections.max(dates));
            month = YearMonth.from(selected != null ? selected : Collections.min(dates));
        }
        repaint();
    }

    /** The service's closed days in the shown months, with their reason ("Yennayer…"). */
    public void setClosedDays(java.util.Map<LocalDate, String> days) {
        closed.clear();
        closed.putAll(days);
        repaint();
    }

    @Override public String getToolTipText(MouseEvent e) {
        LocalDate d = dayAt(e.getX(), e.getY());
        if (d == null) return null;
        if (closed.containsKey(d)) return I18n.f("Service fermé : {0}", closed.get(d));
        if (open.contains(d)) return I18n.t("Places libres");
        return null;
    }

    private double cellW() { return (getWidth() - 6.0 * GAP) / 7.0; }

    /** Arabic reads right to left: the first weekday column is drawn on the right. */
    private boolean rtl() { return !getComponentOrientation().isLeftToRight(); }
    private int visual(int column) { return rtl() ? 6 - column : column; }

    /** The "previous month" arrow is on the starting side (left, or right in Arabic). */
    private boolean onPrevArrow(int x) { return rtl() ? x > getWidth() - ARROW_W : x < ARROW_W; }
    private boolean onNextArrow(int x) { return rtl() ? x < ARROW_W : x > getWidth() - ARROW_W; }

    private LocalDate dayAt(int x, int y) {
        int top = HEADER_H + DOW_H;
        if (y < top) return null;
        int row = (y - top) / ROW_H;
        double cw = cellW();
        int col = (int) (x / (cw + GAP));
        if (row >= ROWS || col > 6 || x - col * (cw + GAP) > cw) return null;
        col = visual(col);
        int offset = month.atDay(1).getDayOfWeek().getValue() - 1;
        int day = row * 7 + col - offset + 1;
        return day >= 1 && day <= month.lengthOfMonth() ? month.atDay(day) : null;
    }

    private void updateHover(int x, int y) {
        LocalDate d = dayAt(x, y);
        LocalDate h = (d != null && open.contains(d)) ? d : null;
        boolean arrow = y < HEADER_H
                && ((onPrevArrow(x) && month.isAfter(minMonth)) || (onNextArrow(x) && month.isBefore(maxMonth)));
        setCursor(h != null || arrow ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
        if (!Objects.equals(h, hover)) { hover = h; repaint(); }
    }

    private void press(int x, int y) {
        if (y < HEADER_H) {
            if (onPrevArrow(x) && month.isAfter(minMonth)) month = month.minusMonths(1);
            else if (onNextArrow(x) && month.isBefore(maxMonth)) month = month.plusMonths(1);
            repaint();
            return;
        }
        LocalDate d = dayAt(x, y);
        if (d != null && open.contains(d)) {
            selected = d;
            repaint();
            onPick.accept(d);
        }
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int w = getWidth();

        // header: month name between two round arrow buttons
        String name = month.getMonth().getDisplayName(TextStyle.FULL, I18n.locale());
        String title = Character.toUpperCase(name.charAt(0)) + name.substring(1) + " " + month.getYear();
        g2.setFont(Theme.font(Font.BOLD, 17));
        FontMetrics fm = g2.getFontMetrics();
        g2.setColor(Theme.DARK);
        g2.drawString(title, (w - fm.stringWidth(title)) / 2, Theme.baseline(fm, HEADER_H));
        arrow(g2, rtl() ? w - 18 : 18, HEADER_H / 2, !rtl(), month.isAfter(minMonth));          // previous
        arrow(g2, rtl() ? 18 : w - 18, HEADER_H / 2, rtl(), month.isBefore(maxMonth));           // next

        // weekday names (the weekend a little lighter)
        double cw = cellW();
        g2.setFont(Theme.font(Font.BOLD, 11));
        fm = g2.getFontMetrics();
        for (int c = 0; c < 7; c++) {
            double x = visual(c) * (cw + GAP);
            String dn = DOW()[c].toUpperCase(I18n.locale());
            g2.setColor(c >= 5 ? Theme.DISABLED : Theme.MUTED);
            g2.drawString(dn, (float) (x + (cw - fm.stringWidth(dn)) / 2), HEADER_H + Theme.baseline(fm, DOW_H));
        }

        // days: a round bubble; available days carry a small dot
        int offset = month.atDay(1).getDayOfWeek().getValue() - 1;
        LocalDate today = LocalDate.now();
        Font bold = Theme.font(Font.BOLD, 15), plain = Theme.font(Font.PLAIN, 15);
        for (int d = 1; d <= month.lengthOfMonth(); d++) {
            LocalDate date = month.atDay(d);
            int idx = offset + d - 1;
            double x = visual(idx % 7) * (cw + GAP);
            double y = HEADER_H + DOW_H + (idx / 7) * ROW_H;
            boolean enabled = open.contains(date), isSel = date.equals(selected), hv = date.equals(hover);
            boolean shut = closed.containsKey(date) && !enabled;
            double size = Math.min(cw, ROW_H - 6) - 2;
            double bx = x + (cw - size) / 2, by = y + (ROW_H - size) / 2;
            java.awt.geom.Ellipse2D.Double bubble = new java.awt.geom.Ellipse2D.Double(bx, by, size, size);

            if (isSel) {
                g2.setColor(Theme.PRIMARY);
                g2.fill(bubble);
            } else if (enabled && hv) {
                g2.setColor(Theme.PEACH);
                g2.fill(bubble);
            }
            if (date.equals(today) && !isSel) {                     // today: a thin ring
                g2.setColor(Theme.ACCENT);
                g2.setStroke(new BasicStroke(1.5f));
                g2.draw(bubble);
            }
            if (isFocusOwner() && date.equals(cursor)) {           // where the keyboard is
                g2.setColor(Theme.ACCENT);
                g2.setStroke(new BasicStroke(2.5f));
                g2.draw(new java.awt.geom.Ellipse2D.Double(bx - 3, by - 3, size + 6, size + 6));
            }
            g2.setFont(enabled ? bold : plain);
            fm = g2.getFontMetrics();
            g2.setColor(isSel ? Color.WHITE : enabled ? Theme.DARK : shut ? Theme.WARNING : Theme.DISABLED);
            String s = String.valueOf(d);
            float ty = (float) (by + (size - fm.getHeight()) / 2 + fm.getAscent() - (enabled ? 3 : 0));
            g2.drawString(s, (float) (x + (cw - fm.stringWidth(s)) / 2), ty);
            if (shut) {                                             // closed: struck through
                g2.setStroke(new BasicStroke(1.4f));
                int sw = fm.stringWidth(s) + 6;
                double mid = by + size / 2;
                g2.draw(new java.awt.geom.Line2D.Double(x + (cw - sw) / 2, mid, x + (cw + sw) / 2, mid));
            }
            if (enabled) {                                          // available: a dot under the number
                double dot = 5;
                g2.setColor(isSel ? Color.WHITE : Theme.SUCCESS);
                g2.fill(new java.awt.geom.Ellipse2D.Double(x + (cw - dot) / 2, by + size - 11, dot, dot));
            }
        }
        g2.dispose();
    }

    private static void arrow(Graphics2D g2, int cx, int cy, boolean left, boolean active) {
        if (active) {
            g2.setColor(Theme.SOFT);
            g2.fillOval(cx - 16, cy - 16, 32, 32);
        }
        g2.setColor(active ? Theme.PRIMARY_TEXT : Theme.BORDER);
        g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        int dx = left ? -3 : 3;
        g2.drawLine(cx - dx, cy - 6, cx + dx, cy);
        g2.drawLine(cx + dx, cy, cx - dx, cy + 6);
    }
}
