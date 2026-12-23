package ui.manager;

import dao.AppointmentDao;
import dao.AvailabilityDao;
import dao.ServiceDao;
import model.Appointment;
import model.AppointmentStatus;
import model.Availability;
import model.Service;
import ui.common.A11y;
import ui.common.ApptParts;
import ui.common.Buttons;
import ui.common.DashTile;
import ui.common.Feedback;
import ui.common.I18n;
import ui.common.PersonCell;
import ui.common.RoundedPanel;
import ui.common.RtlBoxLayout;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import java.awt.BasicStroke;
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
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/**
 * The service's dashboard (managers and department heads), built around one question: "what is my day?"
 * <ol>
 *   <li>the coloured "Aujourd'hui" card: the next appointment (or the next one on another day) and a ring
 *       showing how much of today is handled;</li>
 *   <li>four numbers, each one a door to its page;</li>
 *   <li>today's programme as a timeline, with the one action each appointment needs now
 *       (Confirmer, Présent, Terminé, Absent);</li>
 *   <li>on the side: the requests waiting for a decision, and the week's capacity as bars.</li>
 * </ol>
 * The full list, search and filters live in "Rendez-vous"; this page only shows what needs attention.
 */
public class DashboardScreen extends JPanel {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final Color RED = Theme.ERROR;

    private record Loaded(Service service, List<Appointment> all, List<Availability> windows) {}

    private final AppointmentDao apptDao = new AppointmentDao();
    private final Integer serviceId;
    private final Consumer<String> navigate;
    private final Consumer<Appointment> onOpen;

    private List<Appointment> todayList = List.of();
    private final JPanel body = new JPanel();             // rebuilt on each load
    private final JLabel message = new JLabel(" ");

    public DashboardScreen(Integer serviceId, Consumer<String> navigate) { this(serviceId, navigate, null); }

    /** @param onOpen opens an appointment's detail page (null: the rows are not clickable) */
    public DashboardScreen(Integer serviceId, Consumer<String> navigate, Consumer<Appointment> onOpen) {
        this.serviceId = serviceId;
        this.navigate = navigate;
        this.onOpen = onOpen;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));
        if (serviceId == null) {
            add(ApptParts.label(I18n.t("Tableau de bord"), Theme.font(Font.BOLD, 28), Theme.DARK));
            add(Box.createVerticalStrut(16));
            add(ApptParts.label(I18n.t("Aucun service n'est associé à ce compte."), Theme.BODY, Theme.MUTED));
            return;
        }
        body.setOpaque(false);
        body.setLayout(new RtlBoxLayout(body, BoxLayout.Y_AXIS));
        body.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(body);
        add(Box.createVerticalStrut(8));
        message.setFont(Theme.font(Font.PLAIN, 13));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(message);
        reload();
    }

    // =====================================================================
    // Data
    // =====================================================================
    private void reload() {
        LocalDate d0 = LocalDate.now();
        new SwingWorker<Loaded, Void>() {
            @Override protected Loaded doInBackground() throws Exception {
                Service s = new ServiceDao().findById(serviceId);
                List<Appointment> all = apptDao.findByService(serviceId);
                LocalDate ws = weekStart(d0);
                List<Availability> w = new AvailabilityDao().findByService(serviceId, ws.isBefore(d0) ? ws : d0, ws.plusDays(4));
                return new Loaded(s, all, w);
            }
            @Override protected void done() {
                try {
                    render(get(), d0);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("Impossible de charger le tableau de bord."), true);
                }
            }
        }.execute();
    }

    private void render(Loaded l, LocalDate d0) {
        Service service = l.service();
        int dur = service == null || service.durationMin() <= 0 ? 30 : service.durationMin();
        String serviceName = service == null ? I18n.t("Service") : I18n.data(service.name());
        todayList = l.all().stream()
                .filter(a -> a.date().equals(d0) && a.status() != AppointmentStatus.CANCELLED)
                .sorted(Comparator.comparing(Appointment::startTime)).toList();

        body.removeAll();
        body.add(header(serviceName, d0));
        body.add(Box.createVerticalStrut(20));
        body.add(hero(l, d0));
        body.add(Box.createVerticalStrut(18));
        body.add(numbers(l, d0, dur));
        body.add(Box.createVerticalStrut(18));

        JPanel cols = new JPanel(new GridBagLayout());
        cols.setOpaque(false);
        cols.setAlignmentX(Component.LEFT_ALIGNMENT);
        GridBagConstraints g = new GridBagConstraints();
        g.gridy = 0;
        g.fill = GridBagConstraints.BOTH;
        g.anchor = GridBagConstraints.NORTH;
        g.weighty = 1;
        g.gridx = 0;
        g.weightx = 1;
        cols.add(programme(l, d0), g);
        JPanel side = column();
        side.add(pendingCard(l, d0));
        side.add(Box.createVerticalStrut(18));
        side.add(weekCard(l, d0, dur));
        side.add(Box.createVerticalGlue());
        g.gridx = 1;
        g.weightx = 0;
        g.insets = I18n.orientation().isLeftToRight() ? new Insets(0, 18, 0, 0) : new Insets(0, 0, 0, 18);
        cols.add(side, g);
        cols.setMaximumSize(new Dimension(Integer.MAX_VALUE, cols.getPreferredSize().height));
        body.add(cols);
        body.applyComponentOrientation(I18n.orientation());
        body.revalidate();
        body.repaint();
    }

    // =====================================================================
    // Header and hero
    // =====================================================================
    private JComponent header(String serviceName, LocalDate d0) {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel left = column();
        String greet = LocalTime.now().getHour() < 18 ? I18n.t("Bonjour") : I18n.t("Bonsoir");
        left.add(ApptParts.label(greet, Theme.font(Font.PLAIN, 15), Theme.MUTED));
        left.add(Box.createVerticalStrut(4));
        left.add(ApptParts.label(serviceName + I18n.t(" · Tableau de bord"), Theme.font(Font.BOLD, 30), Theme.DARK));
        row.add(left, BorderLayout.LINE_START);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 8));
        right.setOpaque(false);
        JButton export = Buttons.secondary(I18n.t("Exporter la liste"));
        export.addActionListener(e -> exportList());
        JButton manage = Buttons.primary(I18n.t("Gérer les disponibilités"));
        manage.addActionListener(e -> navigate.accept("availabilities"));
        right.add(export);
        right.add(manage);
        row.add(right, BorderLayout.LINE_END);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    /** "Aujourd'hui": what comes next, and a ring of what is already handled. */
    private JComponent hero(Loaded l, LocalDate d0) {
        LocalDateTime now = LocalDateTime.now();
        Appointment nextToday = todayList.stream()
                .filter(a -> isOpen(a.status()) && !LocalDateTime.of(a.date(), a.startTime().plusMinutes(a.durationMin())).isBefore(now))
                .findFirst().orElse(null);
        Appointment nextLater = l.all().stream()
                .filter(a -> isOpen(a.status()) && a.date().isAfter(d0))
                .min(Comparator.comparing(Appointment::date).thenComparing(Appointment::startTime)).orElse(null);
        int handled = (int) todayList.stream().filter(a -> a.status() == AppointmentStatus.DONE || a.status() == AppointmentStatus.ABSENT).count();
        int total = todayList.size();
        boolean openNow = l.windows().stream().anyMatch(w -> w.slotDate().equals(d0) && !w.blocked()
                && !now.toLocalTime().isBefore(w.startTime()) && now.toLocalTime().isBefore(w.endTime()));

        JPanel h = new JPanel(new BorderLayout(24, 0)) {
            @Override protected void paintComponent(Graphics gr) {
                Graphics2D g2 = (Graphics2D) gr.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth(), hh = getHeight();
                java.awt.Shape shape = new RoundRectangle2D.Float(0, 0, w, hh, 24, 24);
                g2.setPaint(new java.awt.GradientPaint(0, 0, Theme.PRIMARY, w, hh, Theme.GRADIENT_END));
                g2.fill(shape);
                g2.clip(shape);
                g2.setColor(new Color(255, 255, 255, 20));
                g2.fill(new Ellipse2D.Float(w - 330, -160, 440, 440));
                g2.setColor(new Color(255, 255, 255, 12));
                g2.fill(new Ellipse2D.Float(-90, hh - 90, 220, 220));
                g2.dispose();
            }
        };
        h.setOpaque(false);
        h.setAlignmentX(Component.LEFT_ALIGNMENT);
        h.setBorder(BorderFactory.createEmptyBorder(26, 32, 26, 32));

        JPanel words = column();
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        top.setOpaque(false);
        top.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(ApptParts.label(cap(d0.format(I18n.date("EEEE d MMMM"))).toUpperCase(I18n.locale()) + "   ",
                Theme.font(Font.BOLD, 12), new Color(255, 255, 255, 210)));
        top.add(new ApptParts.Pill(openNow ? I18n.t("Service ouvert") : I18n.t("Service fermé"), openNow ? Theme.SUCCESS : RED));
        words.add(top);
        words.add(Box.createVerticalStrut(12));

        String headline, sub;
        Appointment focus = null;
        if (nextToday != null) {
            focus = nextToday;
            boolean running = !now.toLocalTime().isBefore(nextToday.startTime());
            headline = (running ? I18n.t("En ce moment : ") : I18n.t("Prochain : ")) + nextToday.startTime().format(TIME) + " · " + nextToday.studentName();
            long mins = Duration.between(now.toLocalTime(), nextToday.startTime()).toMinutes();
            sub = running ? I18n.data(nullToDash(nextToday.reason()))
                    : (mins < 60 ? I18n.f("Dans {0} min", mins) : I18n.f("Dans {0} h {1}", mins / 60, String.format("%02d", mins % 60)))
                      + " · " + I18n.data(nullToDash(nextToday.reason()));
        } else if (total > 0) {
            headline = I18n.t("Journée terminée");
            sub = I18n.f("{0} rendez-vous traités aujourd'hui. Bon travail !", handled);
        } else {
            headline = I18n.t("Aucun rendez-vous aujourd'hui");
            if (nextLater != null) {
                focus = nextLater;
                sub = I18n.f("Prochain : {0} à {1} · {2}", nextLater.date().format(I18n.date("EEEE d MMMM")),
                        nextLater.startTime().format(TIME), nextLater.studentName());
            } else {
                sub = I18n.t("Aucun rendez-vous à venir. Ouvrez des créneaux pour que les étudiants puissent réserver.");
            }
        }
        words.add(ApptParts.label(headline, Theme.font(Font.BOLD, 28), Color.WHITE));
        words.add(Box.createVerticalStrut(6));
        words.add(ApptParts.para(sub, Theme.font(Font.PLAIN, 15), new Color(255, 255, 255, 220), 640));
        words.add(Box.createVerticalStrut(16));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        actions.setOpaque(false);
        actions.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (focus != null && onOpen != null) {
            final Appointment f = focus;
            actions.add(onHero(I18n.t("Ouvrir le rendez-vous"), () -> onOpen.accept(f)));
            actions.add(Box.createHorizontalStrut(10));
        }
        actions.add(onHero(I18n.t("Tous les rendez-vous"), () -> navigate.accept("appointments")));
        words.add(actions);
        h.add(words, BorderLayout.CENTER);
        h.add(new Ring(handled, total), BorderLayout.LINE_END);
        h.setMaximumSize(new Dimension(Integer.MAX_VALUE, h.getPreferredSize().height));
        return h;
    }

    /** A white button on the coloured card. */
    private static JButton onHero(String text, Runnable click) {
        JButton b = Buttons.secondary(text);
        b.putClientProperty("FlatLaf.style", "arc: 12; borderWidth: 0; focusWidth: 0; background: #FFFFFF; foreground: "
                + hex(Theme.PRIMARY) + "; hoverBackground: #F2F2F7");
        b.setPreferredSize(new Dimension(b.getPreferredSize().width + 10, 40));
        b.addActionListener(e -> click.run());
        return b;
    }

    /** "3 / 8 traités": a ring that fills as the day's appointments are handled. */
    private static final class Ring extends JPanel {
        private final int done, total;

        Ring(int done, int total) {
            this.done = done;
            this.total = total;
            setOpaque(false);
            setPreferredSize(new Dimension(150, 150));
            getAccessibleContext().setAccessibleName(I18n.f("{0} sur {1} rendez-vous traités aujourd'hui", done, total));
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int s = Math.min(getWidth(), getHeight()) - 16, x = (getWidth() - s) / 2, y = (getHeight() - s) / 2;
            g2.setStroke(new BasicStroke(12f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(new Color(255, 255, 255, 50));
            g2.drawOval(x, y, s, s);
            if (total > 0 && done > 0) {
                g2.setColor(Color.WHITE);
                g2.draw(new Arc2D.Float(x, y, s, s, 90, -360f * done / total, Arc2D.OPEN));
            }
            String big = total == 0 ? "—" : done + "/" + total;
            g2.setFont(Theme.font(Font.BOLD, 26));
            FontMetrics fm = g2.getFontMetrics();
            g2.setColor(Color.WHITE);
            g2.drawString(big, getWidth() / 2 - fm.stringWidth(big) / 2, getHeight() / 2 + 4);
            String small = I18n.t("traités");
            g2.setFont(Theme.font(Font.PLAIN, 12));
            fm = g2.getFontMetrics();
            g2.setColor(new Color(255, 255, 255, 200));
            g2.drawString(small, getWidth() / 2 - fm.stringWidth(small) / 2, getHeight() / 2 + 22);
            g2.dispose();
        }
    }

    // =====================================================================
    // Numbers
    // =====================================================================
    private JComponent numbers(Loaded l, LocalDate d0, int dur) {
        LocalDate mon = weekStart(d0);
        int pendingAll = (int) l.all().stream().filter(a -> a.status() == AppointmentStatus.PENDING && !a.date().isBefore(d0)).count();
        int weekBooked = (int) l.all().stream().filter(a -> !a.date().isBefore(mon) && a.date().isBefore(mon.plusDays(5))
                && a.status() != AppointmentStatus.CANCELLED).count();
        int weekCap = 0;
        for (int i = 0; i < 5; i++) weekCap += slots(l.windows(), mon.plusDays(i), dur);
        LocalDate from = d0.minusDays(30);
        long came = l.all().stream().filter(a -> a.date().isAfter(from) && !a.date().isAfter(d0) && a.status() == AppointmentStatus.DONE).count();
        long missed = l.all().stream().filter(a -> a.date().isAfter(from) && !a.date().isAfter(d0) && a.status() == AppointmentStatus.ABSENT).count();
        int todayPending = (int) todayList.stream().filter(a -> a.status() == AppointmentStatus.PENDING).count();

        JPanel row = new JPanel(new GridLayout(1, 4, 16, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(new DashTile(ApptParts.Glyph.CAL, Theme.PRIMARY, I18n.t("Aujourd'hui"), () -> navigate.accept("appointments")).set( String.valueOf(todayList.size()),
                todayPending == 0 ? I18n.t("rendez-vous prévus") : I18n.f("dont {0} à confirmer", todayPending)));
        row.add(new DashTile(ApptParts.Glyph.CLOCK, Theme.WARNING, I18n.t("À confirmer"), () -> navigate.accept("appointments")).set( String.valueOf(pendingAll),
                pendingAll == 0 ? I18n.t("rien en attente") : I18n.t("demandes en attente")));
        row.add(new DashTile(ApptParts.Glyph.CHART, Theme.ACCENT, mon.isAfter(d0) ? I18n.t("Semaine prochaine") : I18n.t("Cette semaine"),
                () -> navigate.accept("availabilities")).set( weekCap == 0 ? String.valueOf(weekBooked) : weekBooked + " / " + weekCap,
                weekCap == 0 ? I18n.t("aucun créneau ouvert") : I18n.f("{0} % de remplissage", Math.round(100f * weekBooked / weekCap))));
        row.add(new DashTile(ApptParts.Glyph.CHECK, Theme.SUCCESS, I18n.t("Présence"), () -> navigate.accept("stats")).set( came + missed == 0 ? "—" : Math.round(100f * came / (came + missed)) + " %",
                I18n.t("sur les 30 derniers jours")));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    // =====================================================================
    // Today's programme
    // =====================================================================
    private JComponent programme(Loaded l, LocalDate d0) {
        RoundedPanel c = card();
        c.add(cardHead(I18n.t("Programme du jour"), todayList.isEmpty() ? cap(d0.format(I18n.date("EEEE d MMMM")))
                : I18n.f("{0} rendez-vous · {1}", todayList.size(), cap(d0.format(I18n.date("EEEE d MMMM")))),
                I18n.t("Tout voir"), () -> navigate.accept("appointments")));
        c.add(Box.createVerticalStrut(14));
        if (todayList.isEmpty()) {
            c.add(empty(I18n.t("Pas de rendez-vous aujourd'hui"), I18n.t("Profitez-en pour préparer les prochains jours.")));
            List<Appointment> next = l.all().stream().filter(a -> isOpen(a.status()) && a.date().isAfter(d0))
                    .sorted(Comparator.comparing(Appointment::date).thenComparing(Appointment::startTime)).limit(4).toList();
            if (!next.isEmpty()) {
                c.add(Box.createVerticalStrut(10));
                c.add(ApptParts.label(I18n.t("PROCHAINS RENDEZ-VOUS"), Theme.font(Font.BOLD, 11), Theme.MUTED));
                c.add(Box.createVerticalStrut(6));
                for (Appointment a : next) c.add(row(a, true));
            }
        } else {
            LocalTime now = LocalTime.now();
            boolean lineDrawn = false;
            for (Appointment a : todayList) {
                if (!lineDrawn && a.startTime().isAfter(now)) {          // "Maintenant": where the day stands
                    c.add(nowLine(now));
                    lineDrawn = true;
                }
                c.add(row(a, false));
            }
        }
        c.add(Box.createVerticalGlue());
        return c;
    }

    /** One appointment: time, photo and name, reason, status, and the one action it needs now. */
    private JComponent row(Appointment a, boolean withDate) {
        JPanel r = new JPanel(new BorderLayout(14, 0)) {
            boolean hover;
            {
                if (onOpen != null) {
                    setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                    addMouseListener(new MouseAdapter() {
                        @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                        @Override public void mouseExited(MouseEvent e) {
                            if (getMousePosition(true) == null) { hover = false; repaint(); }
                        }
                        @Override public void mouseClicked(MouseEvent e) { onOpen.accept(a); }
                    });
                }
            }
            @Override protected void paintComponent(Graphics g) {
                if (hover) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(Theme.HOVER);
                    g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                    g2.dispose();
                }
            }
        };
        r.setOpaque(false);
        r.setAlignmentX(Component.LEFT_ALIGNMENT);
        r.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        JPanel when = column();
        when.setPreferredSize(new Dimension(withDate ? 84 : 58, 10));
        if (withDate) when.add(ApptParts.label(cap(a.date().format(I18n.date("EEE d MMM"))), Theme.font(Font.BOLD, 12), Theme.PRIMARY_TEXT));
        when.add(ApptParts.label(a.startTime().format(TIME), Theme.font(Font.BOLD, withDate ? 13 : 16), Theme.DARK));
        when.add(ApptParts.label(a.durationMin() + I18n.t(" min"), Theme.font(Font.PLAIN, 11), Theme.MUTED));
        JPanel rail = new JPanel(new BorderLayout(12, 0));
        rail.setOpaque(false);
        rail.add(when, BorderLayout.LINE_START);
        JComponent dot = new JComponent() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(ApptParts.fg(a.status()));
                g2.fillRoundRect(0, 2, 4, getHeight() - 4, 4, 4);
                g2.dispose();
            }
        };
        dot.setPreferredSize(new Dimension(4, 40));
        rail.add(dot, BorderLayout.CENTER);
        r.add(rail, BorderLayout.LINE_START);

        JPanel who = column();
        JComponent person = PersonCell.inline(a.studentId(), a.studentName());
        person.setAlignmentX(Component.LEFT_ALIGNMENT);
        who.add(person);
        who.add(Box.createVerticalStrut(2));
        who.add(ApptParts.label(I18n.data(nullToDash(a.reason())), Theme.font(Font.PLAIN, 12), Theme.MUTED));
        r.add(who, BorderLayout.CENTER);

        JPanel end = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 6));
        end.setOpaque(false);
        end.add(new ApptParts.Pill(a.status().label(), ApptParts.fg(a.status())));
        if (!withDate) {
            switch (a.status()) {
                case PENDING -> end.add(quick(I18n.t("Confirmer"), true, a, AppointmentStatus.CONFIRMED));
                case CONFIRMED -> {
                    end.add(quick(I18n.t("Présent"), true, a, AppointmentStatus.IN_PROGRESS));
                    end.add(quick(I18n.t("Absent"), false, a, AppointmentStatus.ABSENT));
                }
                case IN_PROGRESS -> end.add(quick(I18n.t("Terminé"), true, a, AppointmentStatus.DONE));
                default -> { }
            }
        } else if (a.status() == AppointmentStatus.PENDING) {
            end.add(quick(I18n.t("Confirmer"), true, a, AppointmentStatus.CONFIRMED));
        }
        r.add(end, BorderLayout.LINE_END);
        r.setMaximumSize(new Dimension(Integer.MAX_VALUE, r.getPreferredSize().height));
        return r;
    }

    /** A small button that moves the appointment to its next status, with a spinner while it saves. */
    private JButton quick(String text, boolean primary, Appointment a, AppointmentStatus to) {
        JButton b = primary ? Buttons.primary(text) : Buttons.secondary(text);
        b.setFont(Theme.font(Font.BOLD, 12));
        b.setPreferredSize(new Dimension(b.getPreferredSize().width, 32));
        b.addActionListener(e -> changeStatus(b, a, to));
        return b;
    }

    private JComponent nowLine(LocalTime now) {
        JPanel p = new JPanel(new BorderLayout(10, 0)) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(RED);
                int y = getHeight() / 2;
                boolean ltr = getComponentOrientation().isLeftToRight();
                int x0 = ltr ? 90 : 0, x1 = ltr ? getWidth() : getWidth() - 90;
                g2.fillOval(ltr ? x0 - 4 : x1 - 4, y - 4, 8, 8);
                g2.fillRect(x0, y - 1, x1 - x0, 2);
                g2.dispose();
            }
        };
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.setBorder(BorderFactory.createEmptyBorder(2, 10, 2, 10));
        p.add(ApptParts.label(I18n.t("Maintenant") + " " + now.format(TIME), Theme.font(Font.BOLD, 11), RED), BorderLayout.LINE_START);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
        return p;
    }

    // =====================================================================
    // Side cards
    // =====================================================================
    /** The requests waiting for a decision, soonest first; "Confirmer" right there. */
    private JComponent pendingCard(Loaded l, LocalDate d0) {
        List<Appointment> pending = l.all().stream()
                .filter(a -> a.status() == AppointmentStatus.PENDING && !a.date().isBefore(d0))
                .sorted(Comparator.comparing(Appointment::date).thenComparing(Appointment::startTime)).toList();
        RoundedPanel c = sideCard();
        c.add(cardHead(I18n.t("À confirmer"), pending.isEmpty() ? I18n.t("Tout est à jour") : I18n.f("{0} demandes en attente", pending.size()),
                pending.size() > 4 ? I18n.t("Tout voir") : null, () -> navigate.accept("appointments")));
        c.add(Box.createVerticalStrut(10));
        if (pending.isEmpty()) {
            c.add(empty(I18n.t("Aucune demande en attente"), null));
        }
        for (Appointment a : pending.stream().limit(4).toList()) {
            JPanel r = new JPanel(new BorderLayout(10, 0));
            r.setOpaque(false);
            r.setAlignmentX(Component.LEFT_ALIGNMENT);
            r.setBorder(BorderFactory.createEmptyBorder(8, 0, 8, 0));
            JPanel w = column();
            JLabel n = ApptParts.label(a.studentName(), Theme.font(Font.BOLD, 13), Theme.DARK);
            if (onOpen != null) {
                n.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                n.addMouseListener(new MouseAdapter() {
                    @Override public void mouseClicked(MouseEvent e) { onOpen.accept(a); }
                });
            }
            w.add(n);
            w.add(ApptParts.label(cap(a.date().format(I18n.date("EEE d MMM"))) + " · " + a.startTime().format(TIME),
                    Theme.font(Font.PLAIN, 12), Theme.PRIMARY_TEXT));
            r.add(w, BorderLayout.CENTER);
            JPanel btn = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 4));
            btn.setOpaque(false);
            btn.add(quick(I18n.t("Confirmer"), false, a, AppointmentStatus.CONFIRMED));
            r.add(btn, BorderLayout.LINE_END);
            r.setMaximumSize(new Dimension(Integer.MAX_VALUE, r.getPreferredSize().height));
            c.add(r);
        }
        return c;
    }

    /** The working week (Sunday to Thursday): one bar per day, filled by the booked share of its places. */
    private JComponent weekCard(Loaded l, LocalDate d0, int dur) {
        LocalDate mon = weekStart(d0);
        RoundedPanel c = sideCard();
        c.add(cardHead(I18n.t("Capacité de la semaine"), I18n.f("Créneaux de {0} min", dur), I18n.t("Gérer"),
                () -> navigate.accept("availabilities")));
        c.add(Box.createVerticalStrut(14));
        int[] booked = new int[5], cap = new int[5];
        for (int i = 0; i < 5; i++) {
            LocalDate d = mon.plusDays(i);
            booked[i] = (int) l.all().stream().filter(a -> a.date().equals(d) && a.status() != AppointmentStatus.CANCELLED).count();
            cap[i] = slots(l.windows(), d, dur);
        }
        JComponent bars = new JPanel() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                boolean ltr = getComponentOrientation().isLeftToRight();
                int w = getWidth(), h = getHeight(), top = 18, bottom = 22, bh = h - top - bottom;
                double cw = w / 5.0;
                for (int i = 0; i < 5; i++) {
                    int col = ltr ? i : 4 - i;
                    int bw = 26, x = (int) (col * cw + (cw - bw) / 2);
                    LocalDate d = mon.plusDays(i);
                    boolean today = d.equals(d0);
                    g2.setColor(Theme.isDark() ? Theme.SOFT : Theme.NEUTRAL_BG);
                    g2.fillRoundRect(x, top, bw, bh, 10, 10);
                    double ratio = cap[i] == 0 ? 0 : Math.min(1, (double) booked[i] / cap[i]);
                    int fh = (int) Math.round(bh * ratio);
                    if (fh > 0) {
                        g2.setColor(today ? Theme.PRIMARY : new Color(Theme.PRIMARY.getRed(), Theme.PRIMARY.getGreen(), Theme.PRIMARY.getBlue(), 120));
                        g2.fillRoundRect(x, top + bh - fh, bw, fh, 10, 10);
                    }
                    g2.setFont(Theme.font(Font.BOLD, 11));
                    FontMetrics fm = g2.getFontMetrics();
                    String v = cap[i] == 0 ? "—" : booked[i] + "/" + cap[i];
                    g2.setColor(Theme.MUTED);
                    g2.drawString(v, x + bw / 2 - fm.stringWidth(v) / 2, 12);
                    String dn = d.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, I18n.locale()).replace(".", "");
                    dn = cap(dn);
                    g2.setColor(today ? Theme.PRIMARY_TEXT : Theme.MUTED);
                    g2.drawString(dn, x + bw / 2 - fm.stringWidth(dn) / 2, h - 5);
                }
                g2.dispose();
            }
        };
        bars.setOpaque(false);
        bars.setAlignmentX(Component.LEFT_ALIGNMENT);
        bars.setPreferredSize(new Dimension(280, 150));
        bars.setMaximumSize(new Dimension(Integer.MAX_VALUE, 150));
        bars.getAccessibleContext().setAccessibleName(I18n.t("Capacité de la semaine"));
        c.add(bars);
        return c;
    }

    // =====================================================================
    // Actions
    // =====================================================================
    private void changeStatus(JButton source, Appointment a, AppointmentStatus to) {
        Feedback.busy(source, true, null);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                apptDao.updateStatus(a.id(), to);
                return null;
            }
            @Override protected void done() {
                try {
                    get();
                    setMessage(I18n.t("Rendez-vous ") + a.reference() + " : " + to.label().toLowerCase(I18n.locale()) + ".", false);
                    reload();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    Feedback.busy(source, false, null);
                    setMessage(I18n.t("La mise à jour a échoué."), true);
                }
            }
        }.execute();
    }

    private void exportList() {
        if (todayList.isEmpty()) {
            setMessage(I18n.t("Aucun rendez-vous à exporter aujourd'hui."), true);
            return;
        }
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File("rendez-vous-" + LocalDate.now() + ".csv"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        try (BufferedWriter w = Files.newBufferedWriter(f.toPath(), StandardCharsets.UTF_8)) {
            w.write('﻿');
            w.write(I18n.t("Heure;Étudiant;Motif;Statut;Référence\n"));
            for (Appointment a : todayList) {
                w.write(String.join(";", csv(a.startTime().format(TIME)), csv(a.studentName()), csv(a.reason()),
                        csv(a.status().label()), csv(a.reference())));
                w.write("\n");
            }
            setMessage(I18n.t("Liste exportée : ") + f.getName(), false);
        } catch (IOException ex) {
            ex.printStackTrace();
            setMessage(I18n.t("L'export a échoué."), true);
        }
    }

    // =====================================================================
    // Helpers
    // =====================================================================
    /** Sunday of the working week (Sunday–Thursday); on Friday and Saturday, the coming week. */
    private static LocalDate weekStart(LocalDate d0) {
        if (d0.getDayOfWeek() == DayOfWeek.FRIDAY) return d0.plusDays(2);
        if (d0.getDayOfWeek() == DayOfWeek.SATURDAY) return d0.plusDays(1);
        LocalDate ws = d0;
        while (ws.getDayOfWeek() != DayOfWeek.SUNDAY) ws = ws.minusDays(1);
        return ws;
    }

    private static boolean isOpen(AppointmentStatus s) {
        return s == AppointmentStatus.PENDING || s == AppointmentStatus.CONFIRMED || s == AppointmentStatus.IN_PROGRESS;
    }

    private static int slots(List<Availability> windows, LocalDate day, int durationMin) {
        int total = 0;
        for (Availability w : windows) {
            if (w.slotDate().equals(day) && !w.blocked()) {
                total += (int) (Duration.between(w.startTime(), w.endTime()).toMinutes() / durationMin);
            }
        }
        return total;
    }

    private static RoundedPanel card() {
        RoundedPanel c = new RoundedPanel(20, Theme.SURFACE, Theme.BORDER);
        c.setLayout(new RtlBoxLayout(c, BoxLayout.Y_AXIS));
        c.setBorder(BorderFactory.createEmptyBorder(22, 22, 18, 22));
        return c;
    }

    private static RoundedPanel sideCard() {
        RoundedPanel c = new RoundedPanel(20, Theme.SURFACE, Theme.BORDER) {
            @Override public Dimension getPreferredSize() { return new Dimension(340, super.getPreferredSize().height); }
            @Override public Dimension getMaximumSize() { return new Dimension(340, super.getPreferredSize().height); }
        };
        c.setLayout(new RtlBoxLayout(c, BoxLayout.Y_AXIS));
        c.setBorder(BorderFactory.createEmptyBorder(20, 20, 16, 20));
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        return c;
    }

    /** Title, a grey line under it, and an optional link at the end ("Tout voir ›"). */
    private static JComponent cardHead(String title, String sub, String linkText, Runnable link) {
        JPanel h = new JPanel(new BorderLayout(10, 0));
        h.setOpaque(false);
        h.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel w = column();
        w.add(ApptParts.label(title, Theme.font(Font.BOLD, 17), Theme.DARK));
        w.add(Box.createVerticalStrut(2));
        w.add(ApptParts.label(sub, Theme.font(Font.PLAIN, 12), Theme.MUTED));
        h.add(w, BorderLayout.CENTER);
        if (linkText != null) {
            boolean ltr = I18n.orientation().isLeftToRight();
            JLabel l = ApptParts.label(linkText + (ltr ? "  ›" : "  ‹"), Theme.font(Font.BOLD, 13), Theme.ACCENT);
            l.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            l.setVerticalAlignment(JLabel.TOP);
            l.addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) { link.run(); }
            });
            A11y.keyboardClick(l, link);
            h.add(l, BorderLayout.LINE_END);
        }
        h.setMaximumSize(new Dimension(Integer.MAX_VALUE, h.getPreferredSize().height));
        return h;
    }

    /** A calm empty state: a check in a soft circle, a title, an optional line. */
    private static JComponent empty(String title, String sub) {
        JPanel p = new JPanel(new BorderLayout(14, 0));
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.setBorder(BorderFactory.createEmptyBorder(10, 4, 10, 4));
        ApptParts.Glyph g = new ApptParts.Glyph(ApptParts.Glyph.CHECK);
        g.color = Theme.SUCCESS;
        JComponent icon = ApptParts.circled(g);
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(icon, BorderLayout.NORTH);
        p.add(holder, BorderLayout.LINE_START);
        JPanel w = column();
        w.add(ApptParts.label(title, Theme.font(Font.BOLD, 14), Theme.DARK));
        if (sub != null) {
            w.add(Box.createVerticalStrut(2));
            w.add(ApptParts.label(sub, Theme.font(Font.PLAIN, 13), Theme.MUTED));
        }
        p.add(w, BorderLayout.CENTER);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
        return p;
    }

    private static JPanel column() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        return p;
    }

    private static String nullToDash(String s) { return s == null || s.isBlank() ? "—" : s; }

    private static String hex(Color c) { return String.format("#%06X", c.getRGB() & 0xFFFFFF); }

    private static String csv(String s) {
        if (s == null) return "";
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    private static String cap(String s) {
        return s == null || s.isEmpty() ? s : s.substring(0, 1).toUpperCase(I18n.locale()) + s.substring(1);
    }

    private void setMessage(String text, boolean error) {
        message.setText(text);
        Feedback.fadeIn(message, error ? RED : Theme.SUCCESS);
    }
}
