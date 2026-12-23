package ui.common;

import javax.swing.BorderFactory;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingConstants;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A button that shows the chosen date and opens a small month calendar to pick another one. */
public class DatePickerField extends JButton {
    private static DateTimeFormatter SHOWN() { return I18n.date("EEEE dd/MM/yyyy"); }
    private static final Color DISABLED_TEXT = Theme.DISABLED;

    private final LocalDate min;
    private final boolean dimWeekend;
    private LocalDate value;
    private final List<Runnable> listeners = new ArrayList<>();

    /** @param min earliest date that can be chosen (earlier days are greyed out) */
    public DatePickerField(LocalDate min) {
        this(min, true);
    }

    /**
     * @param min        earliest date that can be chosen (earlier days are greyed out)
     * @param dimWeekend true to draw Friday and Saturday in a lighter colour (they stay clickable)
     */
    public DatePickerField(LocalDate min, boolean dimWeekend) {
        this.min = min;
        this.dimWeekend = dimWeekend;
        setHorizontalAlignment(SwingConstants.LEADING);
        setIcon(new CalendarIcon());
        setIconTextGap(10);
        setMargin(new Insets(0, 14, 0, 14));
        setFont(Theme.BODY);
        setFocusPainted(false);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setBackground(Theme.SURFACE);
        refreshText();
        addActionListener(e -> showCalendar());
        // keyboard: the arrows change the date without opening the calendar (a day, or a week up / down)
        arrow("LEFT", -1);
        arrow("RIGHT", 1);
        arrow("UP", -7);
        arrow("DOWN", 7);
        arrow("PAGE_UP", -30);
        arrow("PAGE_DOWN", 30);
    }

    private void arrow(String key, int days) {
        getInputMap(WHEN_FOCUSED).put(javax.swing.KeyStroke.getKeyStroke(key), "date" + key);
        getActionMap().put("date" + key, new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) {
                int d = getComponentOrientation().isLeftToRight() || Math.abs(days) != 1 ? days : -days;   // Arabic: left = later
                LocalDate next = (value == null ? (min != null ? min : LocalDate.now()) : value.plusDays(d));
                if (min != null && next.isBefore(min)) next = min;
                value = next;
                refreshText();
                for (Runnable r : listeners) r.run();
            }
        });
    }

    /** The chosen date, or null if nothing was chosen yet. */
    public LocalDate getDate() { return value; }

    public void setDate(LocalDate d) {
        value = d;
        refreshText();
    }

    public void addChangeListener(Runnable r) { listeners.add(r); }

    private void refreshText() {
        if (value == null) {
            setText(I18n.t("Choisir une date"));
            setForeground(Theme.MUTED);
        } else {
            String t = value.format(SHOWN());
            setText(t.substring(0, 1).toUpperCase(I18n.locale()) + t.substring(1));
            setForeground(Theme.DARK);
        }
        getAccessibleContext().setAccessibleName(getText() + ". " + I18n.t("Flèches pour changer la date, Espace pour ouvrir le calendrier."));
    }

    private void showCalendar() {
        JPopupMenu popup = new JPopupMenu();
        popup.setBorder(BorderFactory.createLineBorder(Theme.BORDER));
        popup.setBackground(Theme.SURFACE);
        popup.add(new CalendarPanel(popup));
        popup.show(this, 0, getHeight() + 4);
    }

    private void choose(LocalDate d, JPopupMenu popup) {
        value = d;
        refreshText();
        popup.setVisible(false);
        for (Runnable r : listeners) r.run();
    }

    // ---------- Month calendar ----------
    private class CalendarPanel extends JPanel {
        private final JPopupMenu popup;
        private final JLabel title = new JLabel("", SwingConstants.CENTER);
        private final JPanel grid = new JPanel(new GridLayout(7, 7, 2, 2));
        private YearMonth shown;

        CalendarPanel(JPopupMenu popup) {
            this.popup = popup;
            LocalDate start = value != null ? value : (min.isAfter(LocalDate.now()) ? min : LocalDate.now());
            shown = YearMonth.from(start);

            setLayout(new BorderLayout(0, 8));
            setBackground(Theme.SURFACE);
            setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
            setPreferredSize(new Dimension(300, 300));

            title.setFont(Theme.font(Font.BOLD, 15));
            title.setForeground(Theme.DARK);
            JPanel head = new JPanel(new BorderLayout());
            head.setOpaque(false);
            head.add(navLink(I18n.rtl() ? "›" : "‹", -1), BorderLayout.LINE_START);   // arrows point outwards in both directions
            head.add(title, BorderLayout.CENTER);
            head.add(navLink(I18n.rtl() ? "‹" : "›", 1), BorderLayout.LINE_END);
            add(head, BorderLayout.NORTH);

            grid.setOpaque(false);
            add(grid, BorderLayout.CENTER);
            rebuild();
        }

        private JLabel navLink(String text, int delta) {
            JLabel l = new JLabel(text, SwingConstants.CENTER);
            l.setFont(Theme.font(Font.BOLD, 20));
            l.setForeground(Theme.DARK);
            l.setPreferredSize(new Dimension(36, 28));
            l.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            l.addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) {
                    shown = shown.plusMonths(delta);
                    rebuild();
                }
            });
            return l;
        }

        private void rebuild() {
            grid.removeAll();
            String month = shown.getMonth().getDisplayName(TextStyle.FULL, I18n.locale());
            title.setText(month.substring(0, 1).toUpperCase(I18n.locale()) + month.substring(1) + " " + shown.getYear());

            String[] names = {I18n.t("Di"), I18n.t("Lu"), I18n.t("Ma"), I18n.t("Me"), I18n.t("Je"), I18n.t("Ve"), I18n.t("Sa")};
            for (String n : names) {
                JLabel l = new JLabel(n, SwingConstants.CENTER);
                l.setFont(Theme.font(Font.BOLD, 12));
                l.setForeground(Theme.MUTED);
                grid.add(l);
            }

            int offset = shown.atDay(1).getDayOfWeek().getValue() % 7;   // Sunday first
            for (int i = 0; i < offset; i++) grid.add(new JLabel(""));
            LocalDate today = LocalDate.now();
            for (int d = 1; d <= shown.lengthOfMonth(); d++) {
                LocalDate date = shown.atDay(d);
                DayOfWeek dow = date.getDayOfWeek();
                boolean closed = dimWeekend && (dow == DayOfWeek.FRIDAY || dow == DayOfWeek.SATURDAY);
                grid.add(new DayCell(d, !date.isBefore(min), date.equals(value), date.equals(today), closed,
                        () -> choose(date, popup)));
            }
            for (int i = 7 + offset + shown.lengthOfMonth(); i < 49; i++) grid.add(new JLabel(""));
            grid.revalidate();
            grid.repaint();
        }
    }

    /** One day of the calendar, painted by hand so it looks the same on every system. */
    private static class DayCell extends JComponent {
        private final String text;
        private final boolean usable;
        private final boolean selected;
        private final boolean today;
        private final boolean closedDay;
        private boolean hover;

        DayCell(int day, boolean usable, boolean selected, boolean today, boolean closedDay, Runnable click) {
            this.text = String.valueOf(day);
            this.usable = usable;
            this.selected = selected;
            this.today = today;
            this.closedDay = closedDay;
            setPreferredSize(new Dimension(38, 34));
            if (usable) {
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                addMouseListener(new MouseAdapter() {
                    @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                    @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                    @Override public void mouseClicked(MouseEvent e) { click.run(); }
                });
            }
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            int size = Math.min(w, h) - 2;
            int x = (w - size) / 2, y = (h - size) / 2;
            if (selected) {
                g2.setColor(Theme.PRIMARY);
                g2.fillRoundRect(x, y, size, size, 10, 10);
            } else if (hover) {
                g2.setColor(Theme.PEACH);
                g2.fillRoundRect(x, y, size, size, 10, 10);
            }
            if (today && !selected) {
                g2.setColor(Theme.ACCENT);
                g2.drawRoundRect(x, y, size - 1, size - 1, 10, 10);
            }
            g2.setFont(Theme.font(selected ? Font.BOLD : Font.PLAIN, 13));
            g2.setColor(selected ? Color.WHITE : !usable ? DISABLED_TEXT : closedDay ? Theme.MUTED : Theme.DARK);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(text, (w - fm.stringWidth(text)) / 2, Theme.baseline(fm, h));
            g2.dispose();
        }
    }

    /** Small calendar drawing shown on the left of the button text. */
    private static class CalendarIcon implements Icon {
        @Override public int getIconWidth() { return 18; }
        @Override public int getIconHeight() { return 18; }

        @Override public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(Theme.MUTED);
            g2.drawRoundRect(x + 1, y + 3, 15, 13, 4, 4);
            g2.fillRect(x + 1, y + 7, 16, 1);
            g2.drawLine(x + 5, y + 1, x + 5, y + 4);
            g2.drawLine(x + 12, y + 1, x + 12, y + 4);
            g2.dispose();
        }
    }
}