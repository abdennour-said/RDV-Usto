package ui.manager;

import ui.common.DashTile;
import ui.common.ApptParts;
import ui.common.Charts;
import ui.common.A11y;
import ui.common.RatingDialog;
import dao.WaitingListDao;
import dao.RatingDao;
import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.AppointmentDao;
import dao.ServiceDao;
import model.Appointment;
import model.AppointmentStatus;
import model.Service;
import ui.common.RoundedPanel;
import ui.common.StatusChip;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;

/** Manager statistics (Figma "Statistiques du service"): totals by status, weekly bars, percentages. */
public class StatsScreen extends JPanel {
    private static final Color RED = Theme.ERROR;
    private static DateTimeFormatter DAY_MONTH() { return I18n.date("d MMM"); }
    private static DateTimeFormatter DAY_MONTH_YEAR() { return I18n.date("d MMM yyyy"); }

    private record Loaded(Service service, List<Appointment> appts, RatingDao.Summary ratings, int waiting) {}

    /** "Satisfaction des étudiants": the ratings given after finished appointments, and the waiting list. */
    private final RoundedPanel satisfaction = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);

    private final AppointmentDao apptDao = new AppointmentDao();
    private final ServiceDao serviceDao = new ServiceDao();
    private final Integer serviceId;

    private List<Appointment> appts = List.of();
    private int weekOffset = 0;

    private final JLabel perimeter = new JLabel(" ");
    private final DashTile[] tiles = new DashTile[4];
    private final Charts.Bars chart = new Charts.Bars();
    private final Charts.Ring ring = new Charts.Ring();
    private final Charts.HBars hours = new Charts.HBars();
    private final Charts.HBars days = new Charts.HBars();
    private final JLabel presence = new JLabel("—");
    private final JLabel presenceLine = new JLabel(" ");
    private final JLabel weekTotal = new JLabel(" ");
    private final JLabel weekLabel = new JLabel(" ");
    private final JLabel message = new JLabel(" ");

    public StatsScreen(Integer serviceId) {
        this.serviceId = serviceId;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        add(label(I18n.t("Statistiques du service"), Theme.font(Font.BOLD, 32), Theme.DARK));   // large title, as on every page (no breadcrumb)
        add(Box.createVerticalStrut(6));

        if (serviceId == null) {
            add(label(I18n.t("Aucun service n'est associé à ce compte."), Theme.BODY, Theme.MUTED));
            add(Box.createVerticalGlue());
            return;
        }

        add(label(I18n.t("Suivez l'activité et les indicateurs du service."), Theme.font(Font.PLAIN, 15), Theme.MUTED));
        add(Box.createVerticalStrut(10));
        perimeter.setFont(Theme.font(Font.BOLD, 12));
        perimeter.setForeground(Theme.PRIMARY_TEXT);
        perimeter.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(perimeter);
        add(Box.createVerticalStrut(18));
        add(statsRow());
        add(Box.createVerticalStrut(20));
        add(twoColumns(chartCard(), breakdownCard(), 360, 0.62, 0.38, 62, 38));
        add(Box.createVerticalStrut(20));
        add(twoColumns(hoursCard(), daysCard(), 360, 0.5, 0.5, 50, 50));
        add(Box.createVerticalStrut(20));
        satisfaction.setLayout(new RtlBoxLayout(satisfaction, BoxLayout.Y_AXIS));
        satisfaction.setBorder(BorderFactory.createEmptyBorder(22, 24, 18, 24));
        satisfaction.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(satisfaction);
        add(Box.createVerticalStrut(8));

        message.setFont(Theme.font(Font.PLAIN, 13));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(message);

        reload();
    }

    // ---------- Layout ----------
    private JPanel statsRow() {
        JPanel row = new JPanel(new GridLayout(1, 4, 16, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        tiles[0] = new DashTile(ApptParts.Glyph.CAL, Theme.PRIMARY, I18n.t("Total rendez-vous"), null);
        tiles[1] = new DashTile(ApptParts.Glyph.CHECK, Theme.SUCCESS, I18n.t("Traités"), null);
        tiles[2] = new DashTile(ApptParts.Glyph.CLOCK, Theme.WARNING, I18n.t("En cours"), null);
        tiles[3] = new DashTile(ApptParts.Glyph.TAG, Theme.ERROR, I18n.t("Annulés"), null);
        String[] tips = {I18n.t("Tous les rendez-vous du service, annulés compris."),
                I18n.t("Rendez-vous terminés ou marqués absents."),
                I18n.t("Rendez-vous en attente, confirmés ou en cours."),
                I18n.t("Rendez-vous annulés.")};
        for (int i = 0; i < 4; i++) {
            tiles[i].setToolTipText(tips[i]);
            row.add(tiles[i]);
        }
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private static RoundedPanel card(String title, String sub) {
        RoundedPanel card = new RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new BorderLayout(0, 14));
        card.setBorder(BorderFactory.createEmptyBorder(22, 24, 20, 24));
        JPanel head = new JPanel();
        head.setOpaque(false);
        head.setLayout(new RtlBoxLayout(head, BoxLayout.Y_AXIS));
        head.add(label(title, Theme.font(Font.BOLD, 18), Theme.DARK));
        if (sub != null) {
            head.add(Box.createVerticalStrut(3));
            head.add(label(sub, Theme.font(Font.PLAIN, 12), Theme.MUTED));
        }
        card.add(head, BorderLayout.NORTH);
        return card;
    }

    private RoundedPanel chartCard() {
        RoundedPanel card = card(I18n.t("Activité hebdomadaire"), null);
        JPanel headRow = new JPanel(new BorderLayout());
        headRow.setOpaque(false);
        JComponent title = (JComponent) card.getComponent(0);
        card.remove(title);
        headRow.add(title, BorderLayout.LINE_START);
        weekLabel.setFont(Theme.font(Font.BOLD, 13));
        weekLabel.setForeground(Theme.DARK);
        weekTotal.setFont(Theme.font(Font.PLAIN, 12));
        weekTotal.setForeground(Theme.MUTED);
        JPanel nav = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
        nav.setOpaque(false);
        nav.add(navLink("‹", I18n.t("Semaine précédente"), () -> changeWeek(-1)));
        nav.add(weekLabel);
        nav.add(navLink("›", I18n.t("Semaine suivante"), () -> changeWeek(1)));
        headRow.add(nav, BorderLayout.LINE_END);
        JPanel north = new JPanel(new BorderLayout(0, 2));
        north.setOpaque(false);
        north.add(headRow, BorderLayout.NORTH);
        north.add(weekTotal, BorderLayout.SOUTH);
        card.add(north, BorderLayout.NORTH);
        card.add(chart, BorderLayout.CENTER);
        return card;
    }

    /** Where the appointments end up: a ring by status, and the attendance rate. */
    private RoundedPanel breakdownCard() {
        RoundedPanel card = card(I18n.t("Répartition"), I18n.t("Tous les rendez-vous du service, par statut."));
        card.add(ring, BorderLayout.CENTER);
        JPanel foot = new JPanel(new BorderLayout(12, 0));
        foot.setOpaque(false);
        foot.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER), BorderFactory.createEmptyBorder(12, 0, 0, 0)));
        JPanel w = new JPanel();
        w.setOpaque(false);
        w.setLayout(new RtlBoxLayout(w, BoxLayout.Y_AXIS));
        w.add(label(I18n.t("Taux de présence"), Theme.font(Font.BOLD, 13), Theme.DARK));
        presenceLine.setFont(Theme.font(Font.PLAIN, 12));
        presenceLine.setForeground(Theme.MUTED);
        presenceLine.setAlignmentX(Component.LEFT_ALIGNMENT);
        w.add(presenceLine);
        foot.add(w, BorderLayout.CENTER);
        presence.setFont(Theme.font(Font.BOLD, 26));
        presence.setForeground(Theme.SUCCESS);
        foot.add(presence, BorderLayout.LINE_END);
        card.add(foot, BorderLayout.SOUTH);
        return card;
    }

    private RoundedPanel hoursCard() {
        RoundedPanel card = card(I18n.t("Heures les plus demandées"), I18n.t("Rendez-vous non annulés, par heure de début."));
        card.add(hours, BorderLayout.CENTER);
        return card;
    }

    private RoundedPanel daysCard() {
        RoundedPanel card = card(I18n.t("Jours les plus chargés"), I18n.t("Rendez-vous non annulés, par jour de la semaine."));
        card.add(days, BorderLayout.CENTER);
        return card;
    }

    private static JPanel twoColumns(JComponent left, JComponent right, int height,
                                     double wLeft, double wRight, int prefLeft, int prefRight) {
        left.setPreferredSize(new Dimension(prefLeft, height));   // small values: the weights decide the split
        right.setPreferredSize(new Dimension(prefRight, height));
        JPanel row = new JPanel(new GridBagLayout());
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.BOTH;
        g.weighty = 1;
        g.gridx = 0;
        g.weightx = wLeft;
        g.insets = new Insets(0, 0, 0, 12);
        row.add(left, g);
        g.gridx = 1;
        g.weightx = wRight;
        g.insets = new Insets(0, 12, 0, 0);
        row.add(right, g);
        row.setPreferredSize(new Dimension(100, height));
        row.setMinimumSize(new Dimension(0, height));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        return row;
    }

    // ---------- Data ----------
    private void reload() {
        new SwingWorker<Loaded, Void>() {
            @Override protected Loaded doInBackground() throws Exception {
                RatingDao.Summary ratings = null;
                int waiting = 0;
                try {
                    ratings = new RatingDao().summary(serviceId);
                    waiting = new WaitingListDao().waitingCount(serviceId);
                } catch (java.sql.SQLException ex) {           // features_v3.sql not run yet: no satisfaction card
                    System.err.println("Ratings not loaded: " + ex.getMessage());
                }
                return new Loaded(serviceDao.findById(serviceId), apptDao.findByService(serviceId), ratings, waiting);
            }
            @Override protected void done() {
                try {
                    Loaded l = get();
                    appts = l.appts();
                    String name = l.service() == null ? "" : I18n.data(l.service().name()).toUpperCase(I18n.locale());
                    perimeter.setText(I18n.t("PÉRIMÈTRE : SERVICE ") + name + I18n.t(" UNIQUEMENT"));
                    fillNumbers();
                    fillChart();
                    fillSatisfaction(l.ratings(), l.waiting());
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("Impossible de charger les statistiques."), true);
                }
            }
        }.execute();
    }

    private int count(AppointmentStatus... statuses) {
        int n = 0;
        for (Appointment a : appts) {
            for (AppointmentStatus s : statuses) {
                if (a.status() == s) {
                    n++;
                    break;
                }
            }
        }
        return n;
    }

    private void fillNumbers() {
        int total = appts.size();
        int treated = count(AppointmentStatus.DONE, AppointmentStatus.ABSENT);
        int pending = count(AppointmentStatus.PENDING, AppointmentStatus.CONFIRMED, AppointmentStatus.IN_PROGRESS);
        int cancelled = count(AppointmentStatus.CANCELLED);

        int done = count(AppointmentStatus.DONE), absent = count(AppointmentStatus.ABSENT);
        long future = appts.stream().filter(a -> !a.date().isBefore(LocalDate.now())
                && a.status() != AppointmentStatus.CANCELLED).count();
        tiles[0].set(String.valueOf(total), I18n.f("dont {0} à venir", future));
        tiles[1].set(String.valueOf(treated), I18n.f("{0} du total", percent(treated, total)));
        tiles[2].set(String.valueOf(pending), I18n.f("{0} du total", percent(pending, total)));
        tiles[3].set(String.valueOf(cancelled), I18n.f("{0} du total", percent(cancelled, total)));

        ring.setData(new String[]{I18n.t("Terminés"), I18n.t("Absents"), I18n.t("En cours"), I18n.t("Annulés")},
                new int[]{done, absent, pending, cancelled},
                new Color[]{Theme.SUCCESS, Theme.WARNING, Theme.ACCENT, Theme.ERROR},
                String.valueOf(total), I18n.t("rendez-vous"));
        presence.setText(done + absent == 0 ? "—" : Math.round(100f * done / (done + absent)) + " %");
        presenceLine.setText(done + absent == 0 ? I18n.t("Aucun rendez-vous passé pour le moment.")
                : I18n.f("{0} présents sur {1} rendez-vous passés", done, done + absent));

        // when students come: start hour, and day of the week (Sunday to Thursday)
        int[] h = new int[9];                                         // 8 h to 16 h
        int[] d = new int[5];
        for (Appointment a : appts) {
            if (a.status() == AppointmentStatus.CANCELLED) continue;
            int hr = a.startTime().getHour();
            if (hr >= 8 && hr <= 16) h[hr - 8]++;
            int dow = a.date().getDayOfWeek().getValue() % 7;          // Sunday = 0
            if (dow < 5) d[dow]++;
        }
        String[] hn = new String[9];
        for (int i = 0; i < 9; i++) hn[i] = String.format("%02d:00", i + 8);
        hours.setData(hn, h);
        String[] dn = new String[5];
        LocalDate sunday = weekStart(LocalDate.now());
        for (int i = 0; i < 5; i++) {
            String name = sunday.plusDays(i).getDayOfWeek().getDisplayName(TextStyle.FULL, I18n.locale());
            dn[i] = name.isEmpty() ? name : name.substring(0, 1).toUpperCase(I18n.locale()) + name.substring(1);
        }
        days.setData(dn, d);
    }

    private void fillSatisfaction(RatingDao.Summary r, int waiting) {
        satisfaction.removeAll();
        satisfaction.setVisible(r != null);
        if (r == null) return;
        satisfaction.add(label(I18n.t("Satisfaction des étudiants"), Theme.font(Font.BOLD, 20), Theme.DARK));
        satisfaction.add(Box.createVerticalStrut(4));
        satisfaction.add(label(I18n.t("Notes données par les étudiants après un rendez-vous terminé."), Theme.font(Font.PLAIN, 13), Theme.MUTED));
        satisfaction.add(Box.createVerticalStrut(14));

        JPanel row = new JPanel(new GridLayout(1, 3, 24, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);

        // 1. the average
        JPanel avg = new JPanel();
        avg.setOpaque(false);
        avg.setLayout(new RtlBoxLayout(avg, BoxLayout.Y_AXIS));
        String value = r.count() == 0 ? "—" : String.format(I18n.locale(), "%.1f", r.average()) + " / 5";
        avg.add(label(value, Theme.font(Font.BOLD, 36), Theme.DARK));
        JLabel st = new JLabel(RatingDialog.starsIcon((int) Math.round(r.average()), 18));
        st.setAlignmentX(Component.LEFT_ALIGNMENT);
        st.getAccessibleContext().setAccessibleName(value);
        avg.add(st);
        avg.add(Box.createVerticalStrut(6));
        avg.add(label(r.count() == 0 ? I18n.t("Aucune note pour le moment.")
                : I18n.f("{0} avis", r.count()), Theme.font(Font.PLAIN, 13), Theme.MUTED));
        avg.add(Box.createVerticalStrut(10));
        avg.add(label(waiting == 0 ? I18n.t("Personne en liste d'attente.")
                : I18n.f("{0} étudiant(s) en liste d'attente sur les jours à venir.", waiting),
                Theme.font(Font.PLAIN, 13), waiting == 0 ? Theme.MUTED : Theme.WARNING));
        row.add(avg);

        // 2. how the stars are spread
        JPanel bars = new JPanel(new GridLayout(5, 1, 0, 6));
        bars.setOpaque(false);
        int max = 1;
        for (int n : r.perStar()) max = Math.max(max, n);
        for (int s = 5; s >= 1; s--) {
            final int count = r.perStar()[s - 1], top = max;
            JPanel line = new JPanel(new BorderLayout(8, 0));
            line.setOpaque(false);
            JLabel number = label(String.valueOf(s), Theme.font(Font.PLAIN, 13), Theme.DARK);
            number.setIcon(RatingDialog.starIcon(12));
            number.setIconTextGap(4);
            number.setHorizontalTextPosition(JLabel.LEADING);
            number.getAccessibleContext().setAccessibleName(I18n.f("{0} étoile(s)", s));
            line.add(number, BorderLayout.LINE_START);
            JComponent bar = new JComponent() {
                @Override protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    int h = 10, y = (getHeight() - h) / 2;
                    g2.setColor(Theme.SOFT);
                    g2.fillRoundRect(0, y, getWidth(), h, h, h);
                    int w = (int) Math.round(getWidth() * (double) count / top);
                    if (w > 0) {
                        g2.setColor(new Color(0xE0A526));
                        int x = getComponentOrientation().isLeftToRight() ? 0 : getWidth() - w;
                        g2.fillRoundRect(x, y, w, h, h, h);
                    }
                    g2.dispose();
                }
            };
            line.add(bar, BorderLayout.CENTER);
            line.add(label(String.valueOf(count), Theme.font(Font.PLAIN, 13), Theme.MUTED), BorderLayout.LINE_END);
            bars.add(line);
        }
        row.add(bars);

        // 3. the latest comments
        JPanel latest = new JPanel();
        latest.setOpaque(false);
        latest.setLayout(new RtlBoxLayout(latest, BoxLayout.Y_AXIS));
        latest.add(label(I18n.t("Derniers avis"), Theme.font(Font.BOLD, 14), Theme.DARK));
        latest.add(Box.createVerticalStrut(6));
        if (r.latest().isEmpty()) latest.add(label(I18n.t("Aucun avis."), Theme.font(Font.PLAIN, 13), Theme.MUTED));
        for (model.Rating x : r.latest().subList(0, Math.min(3, r.latest().size()))) {
            JLabel who = new JLabel(x.studentName() + " · " + x.reference(), RatingDialog.starsIcon(x.stars(), 11), JLabel.LEADING);
            who.setFont(Theme.font(Font.PLAIN, 12));
            who.setForeground(Theme.MUTED);
            who.setHorizontalTextPosition(JLabel.TRAILING);
            who.setAlignmentX(Component.LEFT_ALIGNMENT);
            latest.add(who);
            if (x.comment() != null) {
                String c = x.comment().length() > 110 ? x.comment().substring(0, 109) + "…" : x.comment();
                JLabel t = label("<html><div" + I18n.htmlAlign() + " style='width:230px'>« " + c.replace("&", "&amp;").replace("<", "&lt;")
                        + " »</div></html>", Theme.font(Font.PLAIN, 13), Theme.DARK);
                latest.add(t);
            }
            latest.add(Box.createVerticalStrut(8));
        }
        row.add(latest);
        satisfaction.add(row);
        satisfaction.setMaximumSize(new Dimension(Integer.MAX_VALUE, satisfaction.getPreferredSize().height));
        satisfaction.applyComponentOrientation(I18n.orientation());
        satisfaction.revalidate();
        satisfaction.repaint();
    }

    private static String percent(int part, int total) {
        return total == 0 ? "—" : Math.round(100f * part / total) + " %";
    }

    private void fillChart() {
        LocalDate ws = weekStart(LocalDate.now()).plusWeeks(weekOffset);
        String[] labels = new String[5];
        int[] values = new int[5];
        for (int i = 0; i < 5; i++) {
            LocalDate day = ws.plusDays(i);
            String name = day.getDayOfWeek().getDisplayName(TextStyle.SHORT, I18n.locale()).replace(".", "");
            labels[i] = name.isEmpty() ? name : name.substring(0, 1).toUpperCase(I18n.locale()) + name.substring(1);
            values[i] = (int) appts.stream()
                    .filter(a -> a.date().equals(day) && a.status() != AppointmentStatus.CANCELLED)
                    .count();
        }
        int today = -1;
        for (int i = 0; i < 5; i++) if (ws.plusDays(i).equals(LocalDate.now())) today = i;
        chart.setData(labels, values, today, I18n.t("Aucun rendez-vous cette semaine"));
        weekLabel.setText(ws.format(DAY_MONTH()) + " – " + ws.plusDays(4).format(DAY_MONTH_YEAR()));
        int sum = 0;
        for (int v : values) sum += v;
        weekTotal.setText(weekOffset == 0 ? I18n.f("{0} rendez-vous cette semaine", sum)
                : I18n.f("{0} rendez-vous cette semaine-là", sum));
    }

    private void changeWeek(int delta) {
        weekOffset += delta;
        fillChart();
    }

    /** Sunday of the working week (Friday and Saturday show the next week). */
    private static LocalDate weekStart(LocalDate d0) {
        LocalDate ws = d0;
        if (d0.getDayOfWeek() == DayOfWeek.FRIDAY) {
            ws = d0.plusDays(2);
        } else if (d0.getDayOfWeek() == DayOfWeek.SATURDAY) {
            ws = d0.plusDays(1);
        } else {
            while (ws.getDayOfWeek() != DayOfWeek.SUNDAY) ws = ws.minusDays(1);
        }
        return ws;
    }

    // ---------- Helpers ----------
    private static JLabel navLink(String text, String name, Runnable click) {
        JLabel l = new JLabel(text);
        l.setToolTipText(name);
        l.getAccessibleContext().setAccessibleName(name);
        l.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
        A11y.keyboardClick(l, click);
        l.setFont(Theme.font(Font.BOLD, 18));
        l.setForeground(Theme.DARK);
        l.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        l.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { click.run(); }
        });
        return l;
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private void setMessage(String text, boolean error) {
        message.setText(text);
        message.setForeground(error ? RED : Theme.SUCCESS);
    }

    /** A title label gets the height of the "En attente" chip, so every card's number starts at the same line. */
    private static void sameHeightAsChip(JComponent head) {
        if (head instanceof StatusChip) return;
        int h = new StatusChip(AppointmentStatus.PENDING).getPreferredSize().height;
        Dimension d = head.getPreferredSize();
        head.setPreferredSize(new Dimension(d.width, Math.max(d.height, h)));
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, Math.max(d.height, h)));
    }
}
