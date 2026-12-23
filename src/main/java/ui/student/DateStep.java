package ui.student;

import ui.common.Feedback;
import javax.swing.BorderFactory;
import dao.BookingRuleException;
import java.awt.Dimension;
import javax.swing.JButton;
import ui.common.Buttons;
import ui.common.RoundedPanel;
import dao.WaitingListDao;
import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.AvailabilityDao;
import dao.BookingRules;
import ui.common.Theme;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.GridLayout;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

public class DateStep extends JPanel {
    private final BookingState state;
    private final Runnable onChange;
    private final AvailabilityDao dao = new AvailabilityDao();

    private final JLabel serviceLabel = label(" ", Theme.BODY, Theme.MUTED);
    private final MonthCalendar calendar = new MonthCalendar(this::selectDate);
    /** The free times of the chosen day, in two groups: morning and afternoon. */
    private final JPanel timesBox = column();
    private final JLabel dayTitle = label(" ", Theme.font(Font.BOLD, 17), Theme.DARK);
    private final JLabel daySub = label(" ", Theme.font(Font.PLAIN, 13), Theme.MUTED);
    /** "Votre choix : …" once a day and a time are chosen. */
    private final RoundedPanel choiceBar = new RoundedPanel(14, Theme.PEACH, Theme.WARM_BORDER);
    private final JLabel choiceText = label(" ", Theme.font(Font.BOLD, 14), Theme.PRIMARY_TEXT);
    private final RoundedPanel closedBox = new RoundedPanel(12, Theme.WARNING_BG, Theme.BORDER);
    private final JLabel dateMsg = label(" ", Theme.SMALL, Theme.MUTED);
    /** "Service fermé du … au … : motif" for the closures and holidays of the coming weeks. */
    private final JLabel closedMsg = label(" ", Theme.font(Font.PLAIN, 13), Theme.DARK);
    private final JLabel timeMsg = label(" ", Theme.SMALL, Theme.MUTED);

    /** Under a full day: join the waiting list, or where the student is in it. */
    private final JPanel waitBox = new JPanel();

    private final List<LocalTime> times = new ArrayList<>();
    private final List<ChoiceChip> timeChips = new ArrayList<>();

    public DateStep(BookingState state, Runnable onChange) {
        this.state = state;
        this.onChange = onChange;
        setOpaque(false);
        setLayout(new BorderLayout());

        JPanel head = column();
        head.add(label(I18n.t("Quand souhaitez-vous venir ?"), Theme.font(Font.BOLD, 20), Theme.DARK));
        head.add(Box.createVerticalStrut(4));
        head.add(serviceLabel);
        head.add(Box.createVerticalStrut(14));
        closedBox.setLayout(new BorderLayout(10, 0));
        closedBox.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        closedBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel warn = label("!", Theme.font(Font.BOLD, 13), Color.WHITE);
        warn.setHorizontalAlignment(JLabel.CENTER);
        JPanel warnDot = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.WARNING);
                g2.fillOval(0, 0, 22, 22);
                g2.dispose();
            }
        };
        warnDot.setOpaque(false);
        warnDot.setPreferredSize(new Dimension(22, 22));
        warnDot.add(warn);
        JPanel warnHolder = new JPanel(new BorderLayout());
        warnHolder.setOpaque(false);
        warnHolder.add(warnDot, BorderLayout.NORTH);
        closedBox.add(warnHolder, BorderLayout.LINE_START);
        closedBox.add(closedMsg, BorderLayout.CENTER);
        closedBox.setVisible(false);
        head.add(closedBox);
        head.add(Box.createVerticalStrut(18));
        add(head, BorderLayout.NORTH);

        // left: the month, in its own card, with a legend under it
        RoundedPanel calCard = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
        calCard.setLayout(new BorderLayout());
        calCard.setBorder(BorderFactory.createEmptyBorder(14, 16, 10, 16));
        calCard.add(calendar, BorderLayout.CENTER);
        JPanel legend = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEADING, 16, 0));
        legend.setOpaque(false);
        legend.add(legendItem(Theme.SUCCESS, false, I18n.t("Places libres")));
        legend.add(legendItem(Theme.ACCENT, true, I18n.t("Aujourd'hui")));
        legend.add(legendItem(Theme.WARNING, false, I18n.t("Fermé")));
        calCard.add(legend, BorderLayout.SOUTH);
        calCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel left = column();
        left.add(calCard);
        left.add(Box.createVerticalStrut(6));
        left.add(dateMsg);

        // right: the chosen day, its free times, then the choice
        JPanel right = column();
        right.add(dayTitle);
        right.add(Box.createVerticalStrut(2));
        right.add(daySub);
        right.add(Box.createVerticalStrut(16));
        timesBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        right.add(timesBox);
        right.add(Box.createVerticalStrut(6));
        right.add(timeMsg);
        right.add(Box.createVerticalStrut(10));
        waitBox.setOpaque(false);
        waitBox.setLayout(new RtlBoxLayout(waitBox, BoxLayout.Y_AXIS));
        waitBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        right.add(waitBox);
        choiceBar.setLayout(new BorderLayout(12, 0));
        choiceBar.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        choiceBar.setAlignmentX(Component.LEFT_ALIGNMENT);
        ui.common.NavIcon cal = new ui.common.NavIcon("mine", 22);
        cal.setColor(Theme.PRIMARY_TEXT);
        choiceBar.add(new JLabel(cal), BorderLayout.LINE_START);
        JPanel choiceCol = column();
        choiceCol.add(label(I18n.t("Votre choix"), Theme.font(Font.PLAIN, 12), Theme.PRIMARY_TEXT));
        choiceCol.add(choiceText);
        choiceBar.add(choiceCol, BorderLayout.CENTER);
        choiceBar.setVisible(false);
        right.add(choiceBar);

        JPanel leftWrap = new JPanel(new BorderLayout());
        leftWrap.setOpaque(false);
        leftWrap.add(left, BorderLayout.NORTH);
        JPanel rightWrap = new JPanel(new BorderLayout());
        rightWrap.setOpaque(false);
        rightWrap.add(right, BorderLayout.NORTH);

        JPanel body = new JPanel(new GridLayout(1, 2, 32, 0));
        body.setOpaque(false);
        body.add(leftWrap);
        body.add(rightWrap);
        add(body, BorderLayout.CENTER);
        showDayHeader();
    }

    /** One entry of the legend: a dot (or a ring) and its meaning. */
    private static JComponent legendItem(Color c, boolean ring, String text) {
        JLabel l = new JLabel(text, new javax.swing.Icon() {
            @Override public int getIconWidth() { return 10; }
            @Override public int getIconHeight() { return 10; }
            @Override public void paintIcon(Component comp, java.awt.Graphics g, int x, int y) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(c);
                if (ring) {
                    g2.setStroke(new java.awt.BasicStroke(1.5f));
                    g2.drawOval(x + 1, y + 1, 8, 8);
                } else g2.fillOval(x + 1, y + 1, 8, 8);
                g2.dispose();
            }
        }, JLabel.LEADING);
        l.setFont(Theme.font(Font.PLAIN, 12));
        l.setForeground(Theme.MUTED);
        l.setIconTextGap(6);
        return l;
    }

    /** "Dimanche 13 décembre" and the number of free times, or an invitation to choose a day. */
    private void showDayHeader() {
        if (state.date == null) {
            dayTitle.setText(I18n.t("Choisissez une date"));
            daySub.setText(I18n.t("Les jours marqués d'un point vert ont des places libres."));
        } else {
            String d = state.date.format(I18n.date("EEEE d MMMM"));
            dayTitle.setText(Character.toUpperCase(d.charAt(0)) + d.substring(1));
            daySub.setText(times.isEmpty() ? " "
                    : I18n.f("{0} horaires libres · rendez-vous de {1} min", times.size(), state.service == null ? 0 : state.service.durationMin()));
        }
        showChoice();
    }

    /** The bar "Votre choix : lundi 14 décembre 2026, 09:00 – 09:30". */
    private void showChoice() {
        boolean both = state.date != null && state.time != null && state.service != null;
        if (both) {
            java.time.format.DateTimeFormatter hm = java.time.format.DateTimeFormatter.ofPattern("HH:mm");
            String d = state.date.format(I18n.date("EEEE d MMMM yyyy"));
            choiceText.setText(Character.toUpperCase(d.charAt(0)) + d.substring(1) + " · " + state.time.format(hm)
                    + " – " + state.time.plusMinutes(state.service.durationMin()).format(hm));
        }
        choiceBar.setVisible(both);
        revalidate();
        repaint();
    }

    /** Called each time the student arrives on this step. */
    public void refresh() {
        serviceLabel.setText(state.service == null ? " "
                : I18n.data(state.service.name()) + I18n.t(" · rendez-vous de ") + state.service.durationMin() + I18n.t(" min"));
        calendar.setOpenDates(List.of(), null);
        clearTimes();
        dateMsg.setText(" ");
        timeMsg.setText(" ");
        closedMsg.setText(" ");
        closedBox.setVisible(false);
        calendar.setClosedDays(java.util.Map.of());
        showDayHeader();
        if (state.service == null) return;
        loadClosures(state.service.id());

        final int serviceId = state.service.id();
        new SwingWorker<List<LocalDate>, Void>() {
            @Override protected List<LocalDate> doInBackground() throws Exception {
                return dao.findOpenDates(serviceId, LocalDate.now());
            }
            @Override protected void done() {
                try {
                    List<LocalDate> list = get();
                    if (state.service == null || state.service.id() != serviceId) return;
                    boolean keep = state.date != null && list.contains(state.date);
                    calendar.setOpenDates(list, keep ? state.date : null);
                    java.time.LocalDate wanted = state.wantedDate;
                    state.wantedDate = null;                             // used once
                    if (list.isEmpty()) {
                        dateMsg.setText(I18n.t("Aucune disponibilité n'est ouverte pour ce service pour le moment."));
                    } else if (wanted != null && !keep) {                // the day picked in the calendar is not open here
                        dateMsg.setText(I18n.f("Ce service n'a pas de créneau le {0}. Choisissez une autre date.",
                                wanted.format(I18n.date("EEEE d MMMM"))));
                        dateMsg.setForeground(Theme.WARNING);
                    }
                    if (keep) {
                        loadTimes();
                    } else {
                        state.date = null;
                        state.time = null;
                        onChange.run();
                    }
                } catch (Exception ex) {
                    ex.printStackTrace();
                    dateMsg.setText(I18n.t("Impossible de charger les disponibilités."));
                }
            }
        }.execute();
    }

    /** The closures and public holidays of the next 60 days, grouped into periods with their reason. */
    private void loadClosures(int serviceId) {
        new SwingWorker<java.util.Map<LocalDate, String>, Void>() {
            @Override protected java.util.Map<LocalDate, String> doInBackground() throws Exception {
                return BookingRules.closedDays(serviceId, LocalDate.now(), LocalDate.now().plusDays(60));
            }
            @Override protected void done() {
                try {
                    if (state.service == null || state.service.id() != serviceId) return;
                    calendar.setClosedDays(get());
                    java.util.List<String> lines = new java.util.ArrayList<>();
                    java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("dd/MM");
                    LocalDate start = null, prev = null;
                    String reason = null;
                    for (var e : new java.util.TreeMap<>(get()).entrySet()) {
                        if (start != null && e.getKey().equals(prev.plusDays(1)) && e.getValue().equals(reason)) {
                            prev = e.getKey();
                            continue;
                        }
                        if (start != null) lines.add(period(start, prev, reason, f));
                        start = prev = e.getKey();
                        reason = e.getValue();
                    }
                    if (start != null) lines.add(period(start, prev, reason, f));
                    if (lines.isEmpty()) return;
                    closedMsg.setText("<html><div" + I18n.htmlAlign() + ">" + String.join("<br>", lines.subList(0, Math.min(3, lines.size()))) + "</div></html>");
                    closedBox.setVisible(true);
                    closedBox.setMaximumSize(new Dimension(Integer.MAX_VALUE, closedBox.getPreferredSize().height));
                    revalidate();
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            }
        }.execute();
    }

    private static String period(LocalDate a, LocalDate b, String reason, java.time.format.DateTimeFormatter f) {
        String when = a.equals(b) ? I18n.f("le {0}", a.format(f)) : I18n.f("du {0} au {1}", a.format(f), b.format(f));
        return I18n.f("Service fermé {0} : {1}", when, reason.replace("<", "&lt;"));
    }

    private void selectDate(LocalDate d) {
        state.date = d;
        state.time = null;
        loadTimes();
        showDayHeader();
        onChange.run();
    }

    private void loadTimes() {
        clearTimes();
        timeMsg.setText(" ");
        if (state.service == null || state.date == null) return;

        final LocalDate date = state.date;
        final int serviceId = state.service.id();
        final int duration = state.service.durationMin();
        new SwingWorker<List<LocalTime>, Void>() {
            @Override protected List<LocalTime> doInBackground() throws Exception {
                return dao.findFreeTimes(serviceId, date, duration);
            }
            @Override protected void done() {
                try {
                    List<LocalTime> list = get();
                    if (!date.equals(state.date)) return; // the student already chose another date
                    List<LocalTime> morning = new ArrayList<>(), afternoon = new ArrayList<>();
                    for (LocalTime t : list) (t.isBefore(LocalTime.NOON) ? morning : afternoon).add(t);
                    addGroup(I18n.t("Matin"), morning);
                    addGroup(I18n.t("Après-midi"), afternoon);
                    showDayHeader();
                    if (list.isEmpty()) {
                        timeMsg.setText(I18n.t("Aucun créneau libre ce jour-là. Choisissez une autre date."));
                        loadWaiting(serviceId, date);
                    }
                    if (state.time != null && list.contains(state.time)) markTimes();
                    else state.time = null;
                    timesBox.revalidate();
                    timesBox.repaint();
                    showChoice();
                    onChange.run();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    timeMsg.setText(I18n.t("Impossible de charger les horaires."));
                }
            }
        }.execute();
    }

    // ---------- Waiting list of a full day ----------
    private void loadWaiting(int serviceId, LocalDate date) {
        if (state.studentId <= 0 || date.isBefore(LocalDate.now())) return;
        new SwingWorker<WaitingListDao.Entry, Void>() {
            @Override protected WaitingListDao.Entry doInBackground() throws Exception {
                return new WaitingListDao().entry(state.studentId, serviceId, date);
            }
            @Override protected void done() {
                try {
                    if (!date.equals(state.date)) return;
                    showWaiting(serviceId, date, get());
                } catch (Exception ex) {
                    ex.printStackTrace();                   // no waiting list (table missing): nothing shown
                }
            }
        }.execute();
    }

    private void showWaiting(int serviceId, LocalDate date, WaitingListDao.Entry e) {
        waitBox.removeAll();
        RoundedPanel box = new RoundedPanel(12, e == null ? Theme.HIGHLIGHT : Theme.SUCCESS_BG, Theme.BORDER);
        box.setLayout(new RtlBoxLayout(box, BoxLayout.Y_AXIS));
        box.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel title = label(e == null ? I18n.t("Ce jour est complet.") : I18n.t("Vous êtes sur la liste d'attente."),
                Theme.font(Font.BOLD, 14), Theme.DARK);
        box.add(title);
        box.add(Box.createVerticalStrut(4));
        String text = e == null
                ? I18n.t("Inscrivez-vous sur la liste d'attente : si une place se libère ce jour-là, vous êtes prévenu dans vos notifications.")
                : WaitingListDao.NOTIFIED.equals(e.status())
                    ? I18n.t("Une place s'est libérée : choisissez une autre date puis revenez sur ce jour pour voir l'horaire libre.")
                    : I18n.f("Position {0}. Vous serez prévenu si une place se libère ce jour-là.", e.position());
        box.add(label("<html><div" + I18n.htmlAlign() + " style='width:300px'>" + text + "</div></html>", Theme.font(Font.PLAIN, 13), Theme.DARK));
        box.add(Box.createVerticalStrut(10));
        JButton action = e == null ? Buttons.primary(I18n.t("M'inscrire sur la liste d'attente"))
                                   : Buttons.secondary(I18n.t("Quitter la liste"));
        action.setAlignmentX(Component.LEFT_ALIGNMENT);
        Dimension size = new Dimension(action.getPreferredSize().width + 16, 38);   // full height inside the box layout
        action.setPreferredSize(size);
        action.setMaximumSize(size);
        action.addActionListener(ev -> {
            Feedback.busy(action, true, null);
            new SwingWorker<WaitingListDao.Entry, Void>() {
                @Override protected WaitingListDao.Entry doInBackground() throws Exception {
                    WaitingListDao w = new WaitingListDao();
                    if (e == null) w.join(state.studentId, serviceId, date);
                    else w.leave(state.studentId, serviceId, date);
                    return w.entry(state.studentId, serviceId, date);
                }
                @Override protected void done() {
                    try {
                        WaitingListDao.Entry now = get();
                        if (date.equals(state.date)) showWaiting(serviceId, date, now);
                    } catch (Exception ex) {
                        String rule = BookingRuleException.messageOf(ex);
                        if (rule == null) ex.printStackTrace();
                        timeMsg.setText(rule != null ? rule : I18n.t("La liste d'attente n'a pas pu être mise à jour."));
                        Feedback.busy(action, false, null);
                    }
                }
            }.execute();
        });
        box.add(action);
        box.setMaximumSize(new Dimension(Integer.MAX_VALUE, box.getPreferredSize().height));
        waitBox.add(box);
        waitBox.revalidate();
        waitBox.repaint();
    }

    private void selectTime(LocalTime t) {
        state.time = t;
        markTimes();
        showChoice();
        onChange.run();
    }

    /** "Matin  4" then its times, four per row. */
    private void addGroup(String title, List<LocalTime> group) {
        if (group.isEmpty()) return;
        if (timesBox.getComponentCount() > 0) timesBox.add(Box.createVerticalStrut(16));
        JLabel head = label(title.toUpperCase(I18n.locale()) + "  ·  " + group.size(), Theme.font(Font.BOLD, 11), Theme.MUTED);
        head.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 4));           // Arabic glyphs are wider than measured
        timesBox.add(head);
        timesBox.add(Box.createVerticalStrut(8));
        JPanel grid = new JPanel(new GridLayout(0, 4, 10, 10));
        grid.setOpaque(false);
        grid.setAlignmentX(Component.LEFT_ALIGNMENT);
        for (LocalTime t : group) {
            ChoiceChip chip = ChoiceChip.time(t, () -> selectTime(t));
            times.add(t);
            timeChips.add(chip);
            grid.add(chip);
        }
        grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, grid.getPreferredSize().height));
        timesBox.add(grid);
    }

    private void markTimes() {
        for (int i = 0; i < times.size(); i++) timeChips.get(i).setSelected(times.get(i).equals(state.time));
    }

    private void clearTimes() {
        waitBox.removeAll();
        waitBox.revalidate();
        timesBox.removeAll();
        timeChips.clear();
        times.clear();
        timesBox.revalidate();
        timesBox.repaint();
    }

    private static JPanel column() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        return p;
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}