package ui.common;

import model.Appointment;
import model.AppointmentStatus;
import model.Availability;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.prefs.Preferences;

/**
 * Several ways to look at the same list of appointments, chosen with a segmented control:
 * <ul>
 *   <li><b>Liste</b>: the screen's own table (search, sort, check boxes);</li>
 *   <li><b>Cartes</b>: one card per appointment, "À venir" then "Passés";</li>
 *   <li><b>Calendrier</b>: the month, each day with its appointments;</li>
 *   <li><b>Agenda</b>: the week as time slots, each appointment a block at its hour;</li>
 *   <li><b>Kanban</b>: one column per status (En attente → Confirmé → Terminé → Annulé).</li>
 * </ul>
 * Every view shows the appointments the screen's filters let through, and a click opens the appointment.
 * The choice is remembered on this computer, per screen.
 */
public final class AppointmentViews extends JPanel {

    public enum Kind {
        LIST("Liste"), CARDS("Cartes"), MONTH("Calendrier"), AGENDA("Agenda"), BOARD("Kanban");
        final String fr;
        Kind(String fr) { this.fr = fr; }
    }

    private static final Preferences PREFS = Preferences.userRoot().node("dz/usto/rdv/views");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final String prefKey;
    private final Consumer<Appointment> onOpen;
    private final boolean byStudent;                     // cards name the student (staff) or the service (student)
    private final Kind[] kinds;
    private final CardLayout cards = new CardLayout();
    private final Map<Kind, JToggleButton> buttons = new LinkedHashMap<>();
    private Kind current;
    private List<Appointment> items = List.of();
    private Consumer<LocalDate> onPickDay;               // set: a click on a day (today or later) books on it
    private List<Availability> slots = List.of();       // the service's open windows, drawn behind the agenda
    private java.util.function.BiConsumer<LocalDate, LocalTime> onPickHour;   // set: a click on a free hour opens a slot

    private final CardsView cardsView;
    private final MonthView monthView;
    private final AgendaView agendaView;
    private final BoardView boardView;

    /**
     * @param prefKey   where the chosen view is remembered ("student", "manager", "admin")
     * @param table     the screen's table card (the "Liste" view)
     * @param onOpen    opens an appointment (its details)
     * @param byStudent true for staff screens: cards show the student's name first
     */
    public AppointmentViews(String prefKey, JComponent table, Consumer<Appointment> onOpen, boolean byStudent, Kind... kinds) {
        this.prefKey = prefKey;
        this.onOpen = onOpen;
        this.byStudent = byStudent;
        this.kinds = kinds;
        setOpaque(false);
        setLayout(cards);
        setAlignmentX(Component.LEFT_ALIGNMENT);
        cardsView = has(Kind.CARDS) ? new CardsView() : null;
        monthView = has(Kind.MONTH) ? new MonthView() : null;
        agendaView = has(Kind.AGENDA) ? new AgendaView() : null;
        boardView = has(Kind.BOARD) ? new BoardView() : null;
        add(table, Kind.LIST.name());
        if (cardsView != null) add(cardsView, Kind.CARDS.name());
        if (monthView != null) add(monthView, Kind.MONTH.name());
        if (agendaView != null) add(agendaView, Kind.AGENDA.name());
        if (boardView != null) add(boardView, Kind.BOARD.name());
        Kind saved;
        try {
            saved = Kind.valueOf(PREFS.get(prefKey, Kind.LIST.name()));
        } catch (IllegalArgumentException e) {
            saved = Kind.LIST;
        }
        current = has(saved) ? saved : Kind.LIST;
        cards.show(this, current.name());
    }

    private boolean has(Kind k) {
        for (Kind x : kinds) if (x == k) return true;
        return false;
    }

    /** The current view's preferred height (CardLayout would take the tallest). */
    @Override public Dimension getPreferredSize() {
        for (Component c : getComponents()) if (c.isVisible()) return c.getPreferredSize();
        return super.getPreferredSize();
    }

    @Override public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
    }

    /** The appointments the screen's filters let through; every view follows. */
    public void setAppointments(List<Appointment> shown) {
        items = new ArrayList<>(shown);
        if (cardsView != null) cardsView.fill();
        if (monthView != null) monthView.fill();
        if (agendaView != null) agendaView.fill();
        if (boardView != null) boardView.fill();
        revalidate();
        repaint();
    }

    public Kind current() { return current; }

    /** The service's open windows, shown in the agenda as tinted bands behind the appointments. */
    public void setSlots(List<Availability> list) {
        slots = list == null ? List.of() : new ArrayList<>(list);
        if (agendaView != null) agendaView.week.revalidate();
        if (agendaView != null) agendaView.week.repaint();
    }

    /** In the agenda, a click on a free half hour (later than now, outside any window) calls {@code pick}. */
    public void onPickHour(java.util.function.BiConsumer<LocalDate, LocalTime> pick) {
        onPickHour = pick;
    }

    /** In the month view, a click on the empty part of a day (today or later) calls {@code pick} with that day. */
    public void onPickDay(Consumer<LocalDate> pick) {
        onPickDay = pick;
        if (monthView != null) monthView.repaint();
    }

    /** "Liste | Cartes | Calendrier …": put it in the screen's toolbar. */
    public JComponent switcher() {
        JPanel track = new JPanel() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.isDark() ? Theme.SOFT : Theme.NEUTRAL_BG);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                g2.dispose();
            }
        };
        track.setOpaque(false);
        track.setLayout(new BoxLayout(track, BoxLayout.LINE_AXIS));
        track.setBorder(BorderFactory.createEmptyBorder(3, 3, 3, 3));
        track.getAccessibleContext().setAccessibleName(I18n.t("Affichage"));
        ButtonGroup group = new ButtonGroup();
        for (Kind k : kinds) {
            JToggleButton b = new JToggleButton(I18n.t(k.fr)) {
                @Override protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    if (isSelected()) {
                        g2.setColor(new Color(0, 0, 0, Theme.isDark() ? 60 : 20));
                        g2.fillRoundRect(0, 1, getWidth() - 1, getHeight() - 1, 9, 9);
                        g2.setColor(Theme.isDark() ? new Color(0x636366) : Theme.SURFACE);
                        g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 2, 9, 9);
                    } else if (getModel().isRollover()) {
                        g2.setColor(new Color(0, 0, 0, Theme.isDark() ? 40 : 12));
                        g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 2, 9, 9);
                    }
                    if (isFocusOwner()) {
                        g2.setColor(Theme.ACCENT);
                        g2.setStroke(new BasicStroke(2f));
                        g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 4, 9, 9);
                    }
                    g2.dispose();
                    setForeground(isSelected() ? Theme.DARK : Theme.MUTED);
                    super.paintComponent(g);
                }
            };
            b.setFont(Theme.font(Font.BOLD, 13));
            b.setContentAreaFilled(false);
            b.setBorderPainted(false);
            b.setFocusPainted(false);
            b.setOpaque(false);
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            b.setBorder(BorderFactory.createEmptyBorder(6, 14, 6, 14));
            b.getModel().addChangeListener(e -> b.repaint());
            b.setSelected(k == current);
            b.addActionListener(e -> show(k));
            group.add(b);
            buttons.put(k, b);
            track.add(b);
        }
        Dimension d = track.getPreferredSize();
        track.setPreferredSize(new Dimension(d.width, 36));
        track.setMaximumSize(new Dimension(d.width, 36));
        return track;
    }

    /** Switches at once, no animation: people flip between views often, and they want to compare. */
    private void show(Kind k) {
        if (k == current) return;
        current = k;
        PREFS.put(prefKey, k.name());
        cards.show(this, k.name());
        revalidate();
        if (getParent() != null) getParent().revalidate();
        repaint();
    }

    private void open(Appointment a) { if (onOpen != null) onOpen.accept(a); }

    // =====================================================================
    // Shared drawing
    // =====================================================================
    static Color bg(AppointmentStatus s) {
        return switch (s) {
            case CONFIRMED, DONE, IN_PROGRESS -> Theme.SUCCESS_BG;
            case CANCELLED, ABSENT -> Theme.ERROR_BG;
            default -> Theme.WARNING_BG;
        };
    }

    private String title(Appointment a) { return byStudent ? a.studentName() : I18n.data(a.serviceName()); }

    private static String ellipsize(String s, FontMetrics fm, int room) {
        if (s == null) return "";
        if (fm.stringWidth(s) <= room) return s;
        String dots = "…";
        int n = s.length();
        while (n > 0 && fm.stringWidth(s.substring(0, n) + dots) > room) n--;
        return n <= 0 ? "" : s.substring(0, n) + dots;
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private static JPanel emptyNote() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 40));
        p.setOpaque(false);
        p.add(label(I18n.t("Aucun rendez-vous à afficher."), Theme.font(Font.PLAIN, 14), Theme.MUTED));
        return p;
    }

    /** "‹  Décembre 2026  ›   Aujourd'hui": the navigation of the month and the week. */
    private static JPanel navBar(JLabel title, Runnable prev, Runnable next, Runnable today) {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setBorder(BorderFactory.createEmptyBorder(0, 0, 12, 0));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEADING, 6, 0));
        left.setOpaque(false);
        boolean ltr = I18n.orientation().isLeftToRight();
        JButton p = arrow(ltr ? "‹" : "›", I18n.t("Précédent"), prev);
        JButton n = arrow(ltr ? "›" : "‹", I18n.t("Suivant"), next);
        title.setFont(Theme.font(Font.BOLD, 17));
        title.setForeground(Theme.DARK);
        title.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 8));
        left.add(p);
        left.add(title);
        left.add(n);
        bar.add(left, BorderLayout.LINE_START);
        JButton t = Buttons.secondary(I18n.t("Aujourd'hui"));
        t.setPreferredSize(new Dimension(t.getPreferredSize().width, 34));
        t.addActionListener(e -> today.run());
        JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        right.setOpaque(false);
        right.add(t);
        bar.add(right, BorderLayout.LINE_END);
        return bar;
    }

    private static JButton arrow(String text, String name, Runnable action) {
        JButton b = Buttons.secondary(text);
        b.setFont(Theme.font(Font.BOLD, 18));
        b.setPreferredSize(new Dimension(36, 34));
        b.setToolTipText(name);
        b.getAccessibleContext().setAccessibleName(name);
        b.addActionListener(e -> action.run());
        return b;
    }

    // =====================================================================
    // Cartes
    // =====================================================================
    private final class CardsView extends JPanel {
        CardsView() {
            setOpaque(false);
            setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        }

        void fill() {
            removeAll();
            LocalDate today = LocalDate.now();
            Comparator<Appointment> when = Comparator.comparing(Appointment::date).thenComparing(Appointment::startTime);
            List<Appointment> coming = items.stream().filter(a -> !a.date().isBefore(today)).sorted(when).toList();
            List<Appointment> past = items.stream().filter(a -> a.date().isBefore(today)).sorted(when.reversed()).toList();
            if (items.isEmpty()) add(emptyNote());
            section(I18n.t("À venir"), coming);
            section(I18n.t("Passés"), past);
            applyComponentOrientation(I18n.orientation());
        }

        private void section(String name, List<Appointment> list) {
            if (list.isEmpty()) return;
            if (getComponentCount() > 0) add(Box.createVerticalStrut(18));
            JLabel h = label(name.toUpperCase(I18n.locale()) + "  ·  " + list.size(), Theme.font(Font.BOLD, 12), Theme.MUTED);
            h.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 4));
            add(h);
            add(Box.createVerticalStrut(10));
            JPanel grid = new JPanel(new GridLayout(0, 3, 14, 14));
            grid.setOpaque(false);
            grid.setAlignmentX(Component.LEFT_ALIGNMENT);
            for (Appointment a : list) grid.add(new Card(a));
            grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, grid.getPreferredSize().height));
            add(grid);
        }
    }

    /** One appointment as a card: the day as a small calendar page, who or which service, the time, the status. */
    private final class Card extends JPanel {
        private final Appointment a;
        private boolean hover;
        private final Feedback.Press press = new Feedback.Press(this, 0.97);

        Card(Appointment a) {
            this.a = a;
            setOpaque(false);
            setPreferredSize(new Dimension(240, 104));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFocusable(true);
            getAccessibleContext().setAccessibleName(title(a) + ", " + a.date() + " " + a.startTime().format(TIME) + ", " + a.status().label());
            setToolTipText(a.reference() + (a.reason() == null ? "" : " · " + I18n.data(a.reason())));
            addMouseListener(press.listener());
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mouseClicked(MouseEvent e) { open(a); }
            });
            A11y.keyboardClick(this, () -> open(a));
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent e) { repaint(); }
                @Override public void focusLost(java.awt.event.FocusEvent e) { repaint(); }
            });
        }

        @Override public void paint(Graphics g) {
            Graphics2D g2 = press.scaled(g);
            super.paint(g2);
            g2.dispose();
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean ltr = getComponentOrientation().isLeftToRight();
            if (!Theme.isDark()) {
                g2.setColor(new Color(0, 0, 0, hover ? 22 : 12));
                g2.fill(new RoundRectangle2D.Float(1, 3, w - 2, h - 3, 16, 16));
            }
            g2.setColor(Theme.SURFACE);
            g2.fill(new RoundRectangle2D.Float(0, 0, w - 1, h - 3, 16, 16));
            g2.setColor(isFocusOwner() || hover ? Theme.ACCENT : Theme.BORDER);
            g2.setStroke(new BasicStroke(isFocusOwner() ? 2f : 1f));
            g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, w - 2, h - 4, 16, 16));

            // the little calendar page
            int tw = 50, th = 56, tx = ltr ? 14 : w - 14 - tw, ty = (h - 3 - th) / 2;
            g2.setColor(Theme.CREAM);
            g2.fillRoundRect(tx, ty, tw, th, 12, 12);
            g2.setColor(Theme.PEACH);
            g2.fillRoundRect(tx, ty, tw, 18, 12, 12);
            g2.fillRect(tx, ty + 10, tw, 8);
            String mon = a.date().format(I18n.date("MMM")).replace(".", "").toUpperCase(I18n.locale());
            g2.setFont(Theme.font(Font.BOLD, 10));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Theme.PRIMARY_TEXT);
            g2.drawString(mon, tx + (tw - fm.stringWidth(mon)) / 2, ty + 13);
            String day = String.valueOf(a.date().getDayOfMonth());
            g2.setFont(Theme.font(Font.BOLD, 22));
            fm = g2.getFontMetrics();
            g2.setColor(Theme.DARK);
            g2.drawString(day, tx + (tw - fm.stringWidth(day)) / 2, ty + 18 + (th - 18 + fm.getAscent() - fm.getDescent()) / 2);

            // words
            int x0 = ltr ? tx + tw + 14 : 14, room = w - tw - 14 - 14 - 14;
            g2.setFont(Theme.font(Font.BOLD, 14));
            fm = g2.getFontMetrics();
            String t = ellipsize(title(a), fm, room);
            g2.setColor(Theme.DARK);
            g2.drawString(t, ltr ? x0 : x0 + room - fm.stringWidth(t), 30);
            g2.setFont(Theme.font(Font.PLAIN, 12));
            fm = g2.getFontMetrics();
            String sub = a.startTime().format(TIME) + " – " + a.startTime().plusMinutes(a.durationMin()).format(TIME)
                    + (byStudent ? "  ·  " + I18n.data(a.serviceName()) : (a.reason() == null || a.reason().isBlank() ? "" : "  ·  " + I18n.data(a.reason())));
            sub = ellipsize(sub, fm, room);
            g2.setColor(Theme.MUTED);
            g2.drawString(sub, ltr ? x0 : x0 + room - fm.stringWidth(sub), 50);

            // status chip
            String st = a.status().label();
            g2.setFont(Theme.font(Font.BOLD, 11));
            fm = g2.getFontMetrics();
            int cw = fm.stringWidth(st) + 22, ch = 22, cx = ltr ? x0 : x0 + room - cw, cy = 64;
            g2.setColor(bg(a.status()));
            g2.fillRoundRect(cx, cy, cw, ch, ch, ch);
            g2.setColor(ApptParts.fg(a.status()));
            g2.fillOval(cx + (ltr ? 8 : cw - 14), cy + 8, 6, 6);
            g2.drawString(st, cx + (ltr ? 18 : 6), cy + (ch + fm.getAscent() - fm.getDescent()) / 2);
            g2.dispose();
        }
    }

    // =====================================================================
    // Calendrier (month)
    // =====================================================================
    private final class MonthView extends JPanel {
        private YearMonth month = YearMonth.now();
        private boolean placed;                           // the first data sets the month once
        private final JLabel title = new JLabel();
        private final Grid grid = new Grid();

        MonthView() {
            setOpaque(false);
            setLayout(new BorderLayout());
            add(navBar(title, () -> go(month.minusMonths(1)), () -> go(month.plusMonths(1)), () -> go(YearMonth.now())),
                    BorderLayout.NORTH);
            RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
            card.setLayout(new BorderLayout());
            card.setBorder(BorderFactory.createEmptyBorder(1, 1, 1, 1));
            card.add(grid, BorderLayout.CENTER);
            add(card, BorderLayout.CENTER);
            go(month);
        }

        void fill() {
            if (!placed && !items.isEmpty()) {          // open on the month of the next appointment (or the latest)
                placed = true;
                LocalDate today = LocalDate.now();
                items.stream().map(Appointment::date).filter(d -> !d.isBefore(today)).min(LocalDate::compareTo)
                        .or(() -> items.stream().map(Appointment::date).max(LocalDate::compareTo))
                        .ifPresent(d -> month = YearMonth.from(d));
            }
            go(month);
        }

        private void go(YearMonth m) {
            month = m;
            String t = m.atDay(1).format(I18n.date("MMMM yyyy"));
            title.setText(Character.toUpperCase(t.charAt(0)) + t.substring(1));
            grid.repaint();
        }

        /** The month painted as a grid; each day lists up to three appointments, "+2" for the rest. */
        private final class Grid extends JComponent {
            private static final int HEAD = 34, ROW = 108, CHIP = 22;
            private final List<Rectangle> hitBoxes = new ArrayList<>();
            private final List<Appointment> hitItems = new ArrayList<>();
            private final Map<Rectangle, List<Appointment>> moreBoxes = new LinkedHashMap<>();
            private final Map<Rectangle, LocalDate> dayBoxes = new LinkedHashMap<>();
            private LocalDate hoverDay;

            Grid() {
                setPreferredSize(new Dimension(700, HEAD + 6 * ROW));
                setToolTipText("");
                addMouseListener(new MouseAdapter() {
                    @Override public void mouseClicked(MouseEvent e) {
                        Appointment a = at(e.getX(), e.getY());
                        if (a != null) open(a);
                        else if (moreAt(e.getX(), e.getY()) == null) {
                            LocalDate d = freeDay(e.getX(), e.getY());
                            if (d != null) onPickDay.accept(d);
                        }
                    }
                    @Override public void mouseExited(MouseEvent e) { setHover(null); }
                });
                addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {
                    @Override public void mouseMoved(MouseEvent e) {
                        boolean onItem = at(e.getX(), e.getY()) != null;
                        LocalDate d = onItem || moreAt(e.getX(), e.getY()) != null ? null : freeDay(e.getX(), e.getY());
                        setHover(d);
                        setCursor(Cursor.getPredefinedCursor(onItem || d != null ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                    }
                });
                getAccessibleContext();
            }

            @Override public javax.accessibility.AccessibleContext getAccessibleContext() {
                if (accessibleContext == null) accessibleContext = new AccessibleJComponent() {
                    @Override public String getAccessibleName() { return title.getText(); }
                };
                return accessibleContext;
            }

            private Appointment at(int x, int y) {
                for (int i = 0; i < hitBoxes.size(); i++) if (hitBoxes.get(i).contains(x, y)) return hitItems.get(i);
                return null;
            }

            private List<Appointment> moreAt(int x, int y) {
                for (var m : moreBoxes.entrySet()) if (m.getKey().contains(x, y)) return m.getValue();
                return null;
            }

            /** The day under the mouse, when booking from the calendar is on and the day is today or later. */
            private LocalDate freeDay(int x, int y) {
                if (onPickDay == null) return null;
                for (var d : dayBoxes.entrySet()) {
                    if (d.getKey().contains(x, y) && !d.getValue().isBefore(LocalDate.now())) return d.getValue();
                }
                return null;
            }

            private void setHover(LocalDate d) {
                if (java.util.Objects.equals(d, hoverDay)) return;
                hoverDay = d;
                repaint();
            }

            @Override public String getToolTipText(MouseEvent e) {
                Appointment a = at(e.getX(), e.getY());
                if (a != null) return a.startTime().format(TIME) + " · " + title(a) + " · " + a.status().label();
                LocalDate free = moreAt(e.getX(), e.getY()) == null ? freeDay(e.getX(), e.getY()) : null;
                if (free != null) return I18n.f("Prendre rendez-vous le {0}", free.format(I18n.date("EEEE d MMMM")));
                for (var m : moreBoxes.entrySet()) {
                    if (!m.getKey().contains(e.getPoint())) continue;
                    StringBuilder sb = new StringBuilder("<html>");
                    for (Appointment x : m.getValue()) sb.append(x.startTime().format(TIME)).append(" · ")
                            .append(title(x).replace("<", "&lt;")).append("<br>");
                    return sb.append("</html>").toString();
                }
                return null;
            }

            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                hitBoxes.clear();
                hitItems.clear();
                moreBoxes.clear();
                dayBoxes.clear();
                int w = getWidth();
                boolean ltr = getComponentOrientation().isLeftToRight();
                double cw = w / 7.0;
                LocalDate today = LocalDate.now();

                Map<LocalDate, List<Appointment>> byDay = new TreeMap<>();
                for (Appointment a : items) byDay.computeIfAbsent(a.date(), k -> new ArrayList<>()).add(a);
                for (List<Appointment> l : byDay.values()) l.sort(Comparator.comparing(Appointment::startTime));

                // weekday names
                g2.setFont(Theme.font(Font.BOLD, 11));
                FontMetrics fm = g2.getFontMetrics();
                for (int i = 0; i < 7; i++) {
                    String n = DayOfWeek.of(i + 1).getDisplayName(TextStyle.SHORT, I18n.locale()).replace(".", "").toUpperCase(I18n.locale());
                    int col = ltr ? i : 6 - i;
                    int x = (int) Math.round(col * cw);
                    g2.setColor(i >= 5 ? Theme.DISABLED : Theme.MUTED);
                    g2.drawString(n, x + (int) (cw - fm.stringWidth(n)) / 2, 22);
                }
                g2.setColor(Theme.BORDER);
                g2.drawLine(0, HEAD - 1, w, HEAD - 1);

                LocalDate first = month.atDay(1);
                LocalDate start = first.minusDays(first.getDayOfWeek().getValue() - 1);
                for (int week = 0; week < 6; week++) {
                    int y = HEAD + week * ROW;
                    if (week > 0) {
                        g2.setColor(Theme.BORDER);
                        g2.drawLine(0, y, w, y);
                    }
                    for (int i = 0; i < 7; i++) {
                        LocalDate d = start.plusDays(week * 7L + i);
                        int col = ltr ? i : 6 - i;
                        int x = (int) Math.round(col * cw), cellW = (int) Math.round((col + 1) * cw) - x;
                        boolean inMonth = YearMonth.from(d).equals(month);
                        if (i > 0 || !ltr) {
                            g2.setColor(Theme.BORDER);
                            if (col > 0) g2.drawLine(x, y, x, y + ROW);
                        }
                        if (!inMonth) {
                            g2.setColor(Theme.isDark() ? new Color(255, 255, 255, 6) : new Color(0, 0, 0, 8));
                            g2.fillRect(x + 1, y + 1, cellW - 1, ROW - 1);
                        }
                        dayBoxes.put(new Rectangle(x, y, cellW, ROW), d);
                        if (d.equals(hoverDay)) {                // "+ Réserver" on the free day under the mouse
                            g2.setColor(Theme.isDark() ? new Color(255, 255, 255, 12) : new Color(Theme.PRIMARY.getRed(), Theme.PRIMARY.getGreen(), Theme.PRIMARY.getBlue(), 16));
                            g2.fillRect(x + 1, y + 1, cellW - 1, ROW - 1);
                            String plus = "+ " + I18n.t("Réserver");
                            g2.setFont(Theme.font(Font.BOLD, 11));
                            FontMetrics pf = g2.getFontMetrics();
                            g2.setColor(Theme.PRIMARY_TEXT);
                            g2.drawString(plus, ltr ? x + cellW - 10 - pf.stringWidth(plus) : x + 10, y + 21);
                        }
                        // day number (today: a filled circle)
                        String num = String.valueOf(d.getDayOfMonth());
                        g2.setFont(Theme.font(Font.BOLD, 12));
                        fm = g2.getFontMetrics();
                        int nx = ltr ? x + 10 : x + cellW - 10 - 22, ny = y + 6;
                        if (d.equals(today)) {
                            g2.setColor(Theme.PRIMARY);
                            g2.fillOval(nx, ny, 22, 22);
                            g2.setColor(Color.WHITE);
                        } else {
                            g2.setColor(inMonth ? Theme.DARK : Theme.DISABLED);
                        }
                        g2.drawString(num, nx + (22 - fm.stringWidth(num)) / 2, ny + 15);

                        List<Appointment> list = byDay.getOrDefault(d, List.of());
                        int shownCount = list.size() > 3 ? 2 : list.size();
                        g2.setFont(Theme.font(Font.PLAIN, 11));
                        fm = g2.getFontMetrics();
                        for (int k = 0; k < shownCount; k++) {
                            Appointment a = list.get(k);
                            Rectangle r = new Rectangle(x + 5, y + 32 + k * (CHIP + 3), cellW - 10, CHIP);
                            g2.setColor(bg(a.status()));
                            g2.fillRoundRect(r.x, r.y, r.width, r.height, 8, 8);
                            g2.setColor(ApptParts.fg(a.status()));
                            g2.fillRoundRect(ltr ? r.x : r.x + r.width - 3, r.y + 3, 3, r.height - 6, 3, 3);
                            String text = a.startTime().format(TIME) + " " + title(a);
                            text = ellipsize(text, fm, r.width - 14);
                            g2.setColor(Theme.DARK);
                            g2.drawString(text, ltr ? r.x + 8 : r.x + r.width - 8 - fm.stringWidth(text), r.y + 15);
                            hitBoxes.add(r);
                            hitItems.add(a);
                        }
                        if (list.size() > shownCount) {
                            String more = I18n.f("+{0} autres", list.size() - shownCount);
                            g2.setFont(Theme.font(Font.BOLD, 11));
                            fm = g2.getFontMetrics();
                            int my = y + 32 + shownCount * (CHIP + 3);
                            g2.setColor(Theme.ACCENT);
                            int mx = ltr ? x + 8 : x + cellW - 8 - fm.stringWidth(more);
                            g2.drawString(more, mx, my + 15);
                            moreBoxes.put(new Rectangle(mx - 2, my, fm.stringWidth(more) + 4, CHIP), list.subList(shownCount, list.size()));
                        }
                    }
                }
                g2.dispose();
            }
        }
    }

    // =====================================================================
    // Agenda (week)
    // =====================================================================
    private final class AgendaView extends JPanel {
        private LocalDate monday = LocalDate.now().with(DayOfWeek.MONDAY);
        private boolean placed;
        private final JLabel title = new JLabel();
        final Week week = new Week();

        AgendaView() {
            setOpaque(false);
            setLayout(new BorderLayout());
            add(navBar(title, () -> go(monday.minusWeeks(1)), () -> go(monday.plusWeeks(1)),
                    () -> go(LocalDate.now().with(DayOfWeek.MONDAY))), BorderLayout.NORTH);
            RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
            card.setLayout(new BorderLayout());
            card.setBorder(BorderFactory.createEmptyBorder(1, 1, 1, 1));
            card.add(week, BorderLayout.CENTER);
            add(card, BorderLayout.CENTER);
            go(monday);
        }

        void fill() {
            if (!placed && !items.isEmpty()) {
                placed = true;
                LocalDate today = LocalDate.now();
                boolean thisWeek = items.stream().anyMatch(a -> !a.date().isBefore(monday) && a.date().isBefore(monday.plusDays(7)));
                if (!thisWeek) items.stream().map(Appointment::date).filter(d -> !d.isBefore(today)).min(LocalDate::compareTo)
                        .ifPresent(d -> monday = d.with(DayOfWeek.MONDAY));
            }
            go(monday);
        }

        private void go(LocalDate m) {
            monday = m;
            LocalDate sunday = m.plusDays(6);
            title.setText(I18n.f("Semaine du {0} au {1}", m.format(I18n.date("d MMM")), sunday.format(I18n.date("d MMM yyyy"))));
            week.revalidate();
            week.repaint();
        }

        /** The week painted as columns of days and rows of hours; each appointment a block at its time. */
        private final class Week extends JComponent {
            private static final int HEAD = 46, GUTTER = 54, HOUR = 72;
            private final List<Rectangle> hitBoxes = new ArrayList<>();
            private final List<Appointment> hitItems = new ArrayList<>();
            private final List<Rectangle> slotBoxes = new ArrayList<>();
            private final List<Availability> slotItems = new ArrayList<>();
            private LocalDate hoverDay;                    // the free half hour under the mouse (agenda + manager)
            private LocalTime hoverTime;

            Week() {
                setToolTipText("");
                addMouseListener(new MouseAdapter() {
                    @Override public void mouseClicked(MouseEvent e) {
                        Appointment a = at(e.getX(), e.getY());
                        if (a != null) {
                            open(a);
                            return;
                        }
                        Object[] f = freeAt(e.getX(), e.getY());
                        if (f != null) onPickHour.accept((LocalDate) f[0], (LocalTime) f[1]);
                    }
                    @Override public void mouseExited(MouseEvent e) { setHover(null, null); }
                });
                addMouseMotionListener(new java.awt.event.MouseMotionAdapter() {
                    @Override public void mouseMoved(MouseEvent e) {
                        boolean onItem = at(e.getX(), e.getY()) != null;
                        Object[] f = onItem ? null : freeAt(e.getX(), e.getY());
                        setHover(f == null ? null : (LocalDate) f[0], f == null ? null : (LocalTime) f[1]);
                        setCursor(Cursor.getPredefinedCursor(onItem || f != null ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                    }
                });
            }

            private void setHover(LocalDate d, LocalTime t) {
                if (java.util.Objects.equals(d, hoverDay) && java.util.Objects.equals(t, hoverTime)) return;
                hoverDay = d;
                hoverTime = t;
                repaint();
            }

            /** {day, time} of the free half hour at (x, y), or null: in the past, inside a window, or adding is off. */
            private Object[] freeAt(int x, int y) {
                if (onPickHour == null || y < HEAD) return null;
                boolean ltr = getComponentOrientation().isLeftToRight();
                double cw = (getWidth() - GUTTER) / 7.0;
                int gx0 = ltr ? GUTTER : 0;
                int col = (int) Math.floor((x - gx0) / cw);
                if (col < 0 || col > 6) return null;
                int i = ltr ? col : 6 - col;
                int[] hr = hours();
                int minutes = (int) ((y - HEAD) / (double) HOUR * 60) / 30 * 30;
                LocalTime t = LocalTime.of(hr[0], 0).plusMinutes(minutes);
                if (minutes >= (hr[1] - hr[0]) * 60) return null;
                LocalDate d = monday.plusDays(i);
                if (java.time.LocalDateTime.of(d, t).isBefore(java.time.LocalDateTime.now())) return null;
                for (Availability w : slots) {
                    if (w.slotDate().equals(d) && !t.isBefore(w.startTime()) && t.isBefore(w.endTime())) return null;
                }
                return new Object[]{d, t};
            }

            private Availability slotAt(int x, int y) {
                for (int i = 0; i < slotBoxes.size(); i++) if (slotBoxes.get(i).contains(x, y)) return slotItems.get(i);
                return null;
            }

            @Override public javax.accessibility.AccessibleContext getAccessibleContext() {
                if (accessibleContext == null) accessibleContext = new AccessibleJComponent() {
                    @Override public String getAccessibleName() { return title.getText(); }
                };
                return accessibleContext;
            }

            private int[] hours() {
                int from = 8, to = 17;
                for (Appointment a : inWeek()) {
                    from = Math.min(from, a.startTime().getHour());
                    LocalTime end = a.startTime().plusMinutes(a.durationMin());
                    to = Math.max(to, end.getMinute() > 0 ? end.getHour() + 1 : end.getHour());
                }
                for (Availability w : slots) {
                    if (w.slotDate().isBefore(monday) || !w.slotDate().isBefore(monday.plusDays(7))) continue;
                    from = Math.min(from, w.startTime().getHour());
                    to = Math.max(to, w.endTime().getMinute() > 0 ? w.endTime().getHour() + 1 : w.endTime().getHour());
                }
                return new int[]{from, to};
            }

            private List<Appointment> inWeek() {
                return items.stream().filter(a -> !a.date().isBefore(monday) && a.date().isBefore(monday.plusDays(7))).toList();
            }

            @Override public Dimension getPreferredSize() {
                int[] h = hours();
                return new Dimension(700, HEAD + (h[1] - h[0]) * HOUR + 8);
            }

            private Appointment at(int x, int y) {
                for (int i = 0; i < hitBoxes.size(); i++) if (hitBoxes.get(i).contains(x, y)) return hitItems.get(i);
                return null;
            }

            @Override public String getToolTipText(MouseEvent e) {
                Appointment a = at(e.getX(), e.getY());
                if (a != null) return a.startTime().format(TIME) + " – " + a.startTime().plusMinutes(a.durationMin()).format(TIME)
                        + " · " + title(a) + " · " + a.status().label();
                if (hoverDay != null) return I18n.f("Ouvrir un créneau le {0} à {1}", hoverDay.format(I18n.date("EEEE d MMMM")), hoverTime.format(TIME));
                Availability w = slotAt(e.getX(), e.getY());
                if (w != null) return (w.blocked() ? I18n.t("Créneau bloqué") : I18n.t("Créneau ouvert")) + " · "
                        + w.startTime().format(TIME) + " – " + w.endTime().format(TIME) + " · " + I18n.f("{0} place(s)", w.capacity());
                return null;
            }

            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                hitBoxes.clear();
                hitItems.clear();
                slotBoxes.clear();
                slotItems.clear();
                int w = getWidth();
                boolean ltr = getComponentOrientation().isLeftToRight();
                int[] hr = hours();
                double cw = (w - GUTTER) / 7.0;
                LocalDate today = LocalDate.now();
                int gx0 = ltr ? GUTTER : 0;                    // where the day columns start

                // day headers, today's column tinted
                for (int i = 0; i < 7; i++) {
                    LocalDate d = monday.plusDays(i);
                    int col = ltr ? i : 6 - i;
                    int x = gx0 + (int) Math.round(col * cw), cellW = gx0 + (int) Math.round((col + 1) * cw) - x;
                    if (d.equals(today)) {
                        g2.setColor(Theme.isDark() ? new Color(255, 255, 255, 10) : new Color(Theme.PRIMARY.getRed(), Theme.PRIMARY.getGreen(), Theme.PRIMARY.getBlue(), 14));
                        g2.fillRect(x, 0, cellW, getHeight());
                    }
                    String dn = d.getDayOfWeek().getDisplayName(TextStyle.SHORT, I18n.locale()).replace(".", "").toUpperCase(I18n.locale());
                    g2.setFont(Theme.font(Font.BOLD, 11));
                    FontMetrics fm = g2.getFontMetrics();
                    g2.setColor(i >= 5 ? Theme.DISABLED : Theme.MUTED);
                    g2.drawString(dn, x + (cellW - fm.stringWidth(dn)) / 2, 17);
                    String num = String.valueOf(d.getDayOfMonth());
                    g2.setFont(Theme.font(Font.BOLD, 15));
                    fm = g2.getFontMetrics();
                    int cx = x + cellW / 2;
                    if (d.equals(today)) {
                        g2.setColor(Theme.PRIMARY);
                        g2.fillOval(cx - 13, 21, 26, 22);
                        g2.setColor(Color.WHITE);
                    } else {
                        g2.setColor(Theme.DARK);
                    }
                    g2.drawString(num, cx - fm.stringWidth(num) / 2, 37);
                }
                g2.setColor(Theme.BORDER);
                g2.drawLine(0, HEAD - 1, w, HEAD - 1);

                // hour lines and labels
                g2.setFont(Theme.font(Font.PLAIN, 11));
                FontMetrics fm = g2.getFontMetrics();
                for (int h = hr[0]; h <= hr[1]; h++) {
                    int y = HEAD + (h - hr[0]) * HOUR;
                    String t = String.format("%02d:00", h);
                    g2.setColor(Theme.MUTED);
                    g2.drawString(t, ltr ? GUTTER - 10 - fm.stringWidth(t) : w - GUTTER + 10, y + 4 + (h == hr[0] ? 8 : 0));
                    g2.setColor(Theme.BORDER);
                    g2.drawLine(ltr ? GUTTER : 0, y, ltr ? w : w - GUTTER, y);
                }
                for (int i = 1; i < 7; i++) {
                    int x = gx0 + (int) Math.round(i * cw);
                    g2.drawLine(x, HEAD, x, getHeight());
                }

                // the open windows: a tinted band behind the appointments (grey and striped when blocked)
                for (Availability s : slots) {
                    if (s.slotDate().isBefore(monday) || !s.slotDate().isBefore(monday.plusDays(7))) continue;
                    int i = (int) java.time.temporal.ChronoUnit.DAYS.between(monday, s.slotDate());
                    int col = ltr ? i : 6 - i;
                    int x = gx0 + (int) Math.round(col * cw), cellW = gx0 + (int) Math.round((col + 1) * cw) - x;
                    int y0 = HEAD + (int) Math.round(((s.startTime().getHour() - hr[0]) * 60 + s.startTime().getMinute()) / 60.0 * HOUR);
                    int y1 = HEAD + (int) Math.round(((s.endTime().getHour() - hr[0]) * 60 + s.endTime().getMinute()) / 60.0 * HOUR);
                    Rectangle r = new Rectangle(x + 2, y0 + 1, cellW - 4, Math.max(8, y1 - y0 - 2));
                    Color base = s.blocked() ? Theme.MUTED : Theme.SUCCESS;
                    g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), Theme.isDark() ? 34 : 22));
                    g2.fillRoundRect(r.x, r.y, r.width, r.height, 8, 8);
                    if (s.blocked()) {
                        Graphics2D st = (Graphics2D) g2.create();
                        st.clip(new RoundRectangle2D.Float(r.x, r.y, r.width, r.height, 8, 8));
                        st.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), 40));
                        for (int k = -r.height; k < r.width; k += 10) st.drawLine(r.x + k, r.y + r.height, r.x + k + r.height, r.y);
                        st.dispose();
                    }
                    g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), 90));
                    g2.setStroke(new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f, new float[]{4f, 3f}, 0f));
                    g2.drawRoundRect(r.x, r.y, r.width, r.height, 8, 8);
                    g2.setStroke(new BasicStroke(1f));
                    String tag = s.blocked() ? I18n.t("Bloqué") : I18n.f("{0} place(s)", s.capacity());
                    g2.setFont(Theme.font(Font.BOLD, 10));
                    FontMetrics tf = g2.getFontMetrics();
                    g2.setColor(s.blocked() ? Theme.MUTED : Theme.SUCCESS);
                    g2.drawString(tag, ltr ? r.x + r.width - 6 - tf.stringWidth(tag) : r.x + 6, r.y + r.height - 6);
                    slotBoxes.add(r);
                    slotItems.add(s);
                }

                // "+ Ouvrir un créneau": the free half hour under the mouse (one hour tall, as the form proposes)
                if (hoverDay != null) {
                    int i = (int) java.time.temporal.ChronoUnit.DAYS.between(monday, hoverDay);
                    int col = ltr ? i : 6 - i;
                    int x = gx0 + (int) Math.round(col * cw), cellW = gx0 + (int) Math.round((col + 1) * cw) - x;
                    int y = HEAD + (int) Math.round(((hoverTime.getHour() - hr[0]) * 60 + hoverTime.getMinute()) / 60.0 * HOUR);
                    Rectangle r = new Rectangle(x + 3, y + 1, cellW - 6, HOUR - 2);
                    g2.setColor(new Color(Theme.PRIMARY.getRed(), Theme.PRIMARY.getGreen(), Theme.PRIMARY.getBlue(), 22));
                    g2.fillRoundRect(r.x, r.y, r.width, r.height, 8, 8);
                    g2.setColor(Theme.ACCENT);
                    g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1f, new float[]{5f, 3f}, 0f));
                    g2.drawRoundRect(r.x, r.y, r.width, r.height, 8, 8);
                    g2.setStroke(new BasicStroke(1f));
                    g2.setFont(Theme.font(Font.BOLD, 11));
                    FontMetrics hf = g2.getFontMetrics();
                    String l1 = "+ " + hoverTime.format(TIME);
                    String l2 = ellipsize(I18n.t("Ouvrir un créneau"), hf, r.width - 14);
                    g2.setColor(Theme.PRIMARY_TEXT);
                    g2.drawString(l1, ltr ? r.x + 8 : r.x + r.width - 8 - hf.stringWidth(l1), r.y + 17);
                    g2.drawString(l2, ltr ? r.x + 8 : r.x + r.width - 8 - hf.stringWidth(l2), r.y + 32);
                }

                // the appointments, side by side when they overlap
                Map<LocalDate, List<Appointment>> byDay = new TreeMap<>();
                for (Appointment a : inWeek()) byDay.computeIfAbsent(a.date(), k -> new ArrayList<>()).add(a);
                for (var e : byDay.entrySet()) {
                    List<Appointment> list = e.getValue();
                    list.sort(Comparator.comparing(Appointment::startTime));
                    List<LocalTime> laneEnds = new ArrayList<>();
                    int[] lane = new int[list.size()];
                    for (int k = 0; k < list.size(); k++) {
                        Appointment a = list.get(k);
                        int l = 0;
                        while (l < laneEnds.size() && laneEnds.get(l).isAfter(a.startTime())) l++;
                        if (l == laneEnds.size()) laneEnds.add(null);
                        laneEnds.set(l, a.startTime().plusMinutes(a.durationMin()));
                        lane[k] = l;
                    }
                    int lanes = Math.max(1, laneEnds.size());
                    int i = (int) java.time.temporal.ChronoUnit.DAYS.between(monday, e.getKey());
                    int col = ltr ? i : 6 - i;
                    int x = gx0 + (int) Math.round(col * cw), cellW = gx0 + (int) Math.round((col + 1) * cw) - x;
                    for (int k = 0; k < list.size(); k++) {
                        Appointment a = list.get(k);
                        double startMin = (a.startTime().getHour() - hr[0]) * 60 + a.startTime().getMinute();
                        int y = HEAD + (int) Math.round(startMin / 60.0 * HOUR) + 1;
                        int h = Math.max(24, (int) Math.round(a.durationMin() / 60.0 * HOUR) - 2);
                        int lw = (cellW - 6) / lanes;
                        int laneIndex = ltr ? lane[k] : lanes - 1 - lane[k];
                        Rectangle r = new Rectangle(x + 3 + laneIndex * lw, y, lw - 2, h);
                        g2.setColor(bg(a.status()));
                        g2.fillRoundRect(r.x, r.y, r.width, r.height, 8, 8);
                        g2.setColor(ApptParts.fg(a.status()));
                        g2.fillRoundRect(ltr ? r.x : r.x + r.width - 3, r.y, 3, r.height, 3, 3);
                        Graphics2D t = (Graphics2D) g2.create();
                        t.clipRect(r.x + 4, r.y, r.width - 8, r.height);
                        t.setFont(Theme.font(Font.BOLD, 11));
                        FontMetrics f2 = t.getFontMetrics();
                        String time = a.startTime().format(TIME);
                        int tw = f2.stringWidth(time);
                        t.setColor(ApptParts.fg(a.status()));
                        t.drawString(time, ltr ? r.x + 8 : r.x + r.width - 8 - tw, r.y + 15);
                        t.setFont(Theme.font(Font.BOLD, 11));
                        f2 = t.getFontMetrics();
                        String n = ellipsize(title(a), f2, r.width - 22 - tw);   // the name beside the time
                        t.setColor(Theme.DARK);
                        t.drawString(n, ltr ? r.x + 14 + tw : r.x + r.width - 14 - tw - f2.stringWidth(n), r.y + 15);
                        if (h >= 34 && a.reason() != null && !a.reason().isBlank()) {
                            t.setFont(Theme.font(Font.PLAIN, 11));
                            f2 = t.getFontMetrics();
                            String why = ellipsize(I18n.data(a.reason()), f2, r.width - 14);
                            t.setColor(Theme.MUTED);
                            t.drawString(why, ltr ? r.x + 8 : r.x + r.width - 8 - f2.stringWidth(why), r.y + 30);
                        }
                        t.dispose();
                        hitBoxes.add(r);
                        hitItems.add(a);
                    }
                }

                // now: a red line across today
                LocalTime now = LocalTime.now();
                if (!today.isBefore(monday) && today.isBefore(monday.plusDays(7)) && now.getHour() >= hr[0] && now.getHour() < hr[1]) {
                    int i = (int) java.time.temporal.ChronoUnit.DAYS.between(monday, today);
                    int col = ltr ? i : 6 - i;
                    int x = gx0 + (int) Math.round(col * cw), cellW = gx0 + (int) Math.round((col + 1) * cw) - x;
                    int y = HEAD + (int) Math.round(((now.getHour() - hr[0]) * 60 + now.getMinute()) / 60.0 * HOUR);
                    g2.setColor(Theme.ERROR);
                    g2.setStroke(new BasicStroke(2f));
                    g2.drawLine(x, y, x + cellW, y);
                    g2.fillOval(ltr ? x - 4 : x + cellW - 4, y - 4, 8, 8);
                }
                if (inWeek().isEmpty()) {
                    String none = I18n.t("Aucun rendez-vous cette semaine.");
                    g2.setFont(Theme.font(Font.PLAIN, 13));
                    fm = g2.getFontMetrics();
                    g2.setColor(Theme.MUTED);
                    g2.drawString(none, gx0 + (int) ((w - GUTTER) - fm.stringWidth(none)) / 2, HEAD + 2 * HOUR);
                }
                g2.dispose();
            }
        }
    }

    // =====================================================================
    // Kanban
    // =====================================================================
    private final class BoardView extends JPanel {
        private static final int MAX = 20;

        BoardView() {
            setOpaque(false);
            setLayout(new GridLayout(1, 4, 14, 0));
        }

        void fill() {
            removeAll();
            column(I18n.t("En attente"), Theme.WARNING, items.stream().filter(a -> a.status() == AppointmentStatus.PENDING).toList());
            column(I18n.t("Confirmé"), Theme.PRIMARY, items.stream()
                    .filter(a -> a.status() == AppointmentStatus.CONFIRMED || a.status() == AppointmentStatus.IN_PROGRESS).toList());
            column(I18n.t("Terminé"), Theme.SUCCESS, items.stream().filter(a -> a.status() == AppointmentStatus.DONE).toList());
            column(I18n.t("Annulé / absent"), Theme.ERROR, items.stream()
                    .filter(a -> a.status() == AppointmentStatus.CANCELLED || a.status() == AppointmentStatus.ABSENT).toList());
            applyComponentOrientation(I18n.orientation());
        }

        private void column(String name, Color color, List<Appointment> list) {
            RoundedPanel col = new RoundedPanel(16, Theme.isDark() ? Theme.SOFT : Theme.NEUTRAL_BG, Theme.isDark() ? Theme.SOFT : Theme.NEUTRAL_BG);
            col.setLayout(new RtlBoxLayout(col, BoxLayout.Y_AXIS));
            col.setBorder(BorderFactory.createEmptyBorder(12, 10, 12, 10));
            JPanel head = new JPanel(new BorderLayout(8, 0));
            head.setOpaque(false);
            head.setAlignmentX(Component.LEFT_ALIGNMENT);
            head.setBorder(BorderFactory.createEmptyBorder(0, 4, 10, 4));
            JComponent dot = new JComponent() {
                @Override protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(color);
                    g2.fillOval(0, (getHeight() - 9) / 2, 9, 9);
                    g2.dispose();
                }
            };
            dot.setPreferredSize(new Dimension(9, 18));
            head.add(dot, BorderLayout.LINE_START);
            head.add(label(name, Theme.font(Font.BOLD, 13), Theme.DARK), BorderLayout.CENTER);
            head.add(label(String.valueOf(list.size()), Theme.font(Font.BOLD, 12), Theme.MUTED), BorderLayout.LINE_END);
            head.setMaximumSize(new Dimension(Integer.MAX_VALUE, head.getPreferredSize().height));
            col.add(head);
            List<Appointment> sorted = new ArrayList<>(list);
            sorted.sort(Comparator.comparing(Appointment::date).thenComparing(Appointment::startTime));
            for (int i = 0; i < Math.min(MAX, sorted.size()); i++) {
                Mini m = new Mini(sorted.get(i));
                m.setAlignmentX(Component.LEFT_ALIGNMENT);
                col.add(m);
                col.add(Box.createVerticalStrut(8));
            }
            if (sorted.size() > MAX) {
                col.add(label(I18n.f("+{0} autres", sorted.size() - MAX), Theme.font(Font.BOLD, 12), Theme.MUTED));
            }
            if (sorted.isEmpty()) {
                JLabel none = label(I18n.t("Aucun"), Theme.font(Font.PLAIN, 12), Theme.DISABLED);
                none.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
                col.add(none);
            }
            col.add(Box.createVerticalGlue());
            JPanel holder = new JPanel(new BorderLayout());
            holder.setOpaque(false);
            holder.add(col, BorderLayout.NORTH);
            add(holder);
        }
    }

    /** A small card of the Kanban: who, when, why. */
    private final class Mini extends JPanel {
        private final Appointment a;
        private boolean hover;
        private final Feedback.Press press = new Feedback.Press(this, 0.97);

        Mini(Appointment a) {
            this.a = a;
            setOpaque(false);
            setPreferredSize(new Dimension(180, 70));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 70));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFocusable(true);
            setToolTipText(a.reference());
            getAccessibleContext().setAccessibleName(title(a) + ", " + a.date() + " " + a.startTime().format(TIME));
            addMouseListener(press.listener());
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mouseClicked(MouseEvent e) { open(a); }
            });
            A11y.keyboardClick(this, () -> open(a));
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent e) { repaint(); }
                @Override public void focusLost(java.awt.event.FocusEvent e) { repaint(); }
            });
        }

        @Override public void paint(Graphics g) {
            Graphics2D g2 = press.scaled(g);
            super.paint(g2);
            g2.dispose();
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean ltr = getComponentOrientation().isLeftToRight();
            g2.setColor(Theme.SURFACE);
            g2.fillRoundRect(0, 0, w - 1, h - 1, 12, 12);
            g2.setColor(isFocusOwner() || hover ? Theme.ACCENT : Theme.BORDER);
            g2.setStroke(new BasicStroke(isFocusOwner() ? 2f : 1f));
            g2.drawRoundRect(0, 0, w - 1, h - 1, 12, 12);
            int room = w - 24;
            g2.setFont(Theme.font(Font.BOLD, 13));
            FontMetrics fm = g2.getFontMetrics();
            String t = ellipsize(title(a), fm, room);
            g2.setColor(Theme.DARK);
            g2.drawString(t, ltr ? 12 : w - 12 - fm.stringWidth(t), 22);
            g2.setFont(Theme.font(Font.PLAIN, 12));
            fm = g2.getFontMetrics();
            String when = a.date().format(I18n.date("EEE d MMM")) + "  ·  " + a.startTime().format(TIME);
            when = ellipsize(when, fm, room);
            g2.setColor(Theme.PRIMARY_TEXT);
            g2.drawString(when, ltr ? 12 : w - 12 - fm.stringWidth(when), 41);
            String why = a.reason() == null || a.reason().isBlank() ? a.reference() : I18n.data(a.reason());
            why = ellipsize(why, fm, room);
            g2.setColor(Theme.MUTED);
            g2.drawString(why, ltr ? 12 : w - 12 - fm.stringWidth(why), 58);
            g2.dispose();
        }
    }
}
