package ui.admin;

import ui.common.DashTile;
import ui.common.ApptParts;
import ui.common.Buttons;
import ui.common.Brand;
import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.AdminDao;
import dao.AdminDao.AccountRow;
import dao.AdminDao.DayActivity;
import dao.AdminDao.ServiceOverview;
import dao.AuditDao;
import dao.AuditDao.AuditEntry;
import model.Role;
import ui.common.HeroPanel;
import ui.common.ProgressBar;
import ui.common.RoundedPanel;
import ui.common.StatusChip;
import ui.common.ServiceIcon;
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
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/** Administrator overview (Figma "Vue d'ensemble"): figures, activity chart, alerts, services, accounts, audit. */
public class AdminDashboardScreen extends JPanel {
    private static final Color RED = Theme.ERROR;
    private static final Color ON_DARK = new Color(0xE9DCCF);
    private static final Color BEIGE = Theme.WARM_BORDER;
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH'h'mm");
    private static DateTimeFormatter LONG_DATE() { return I18n.date("EEEE d MMMM yyyy"); }
    private static DateTimeFormatter DAY_LABEL() { return I18n.date("EEE d"); }
    private static final DateTimeFormatter AUDIT_TIME = DateTimeFormatter.ofPattern("HH'h'mm");

    private record Loaded(int today, int yesterday, int[] services, int managers, int students, int inactive,
                          double presence, List<DayActivity> activity, List<ServiceOverview> overview,
                          List<AccountRow> accounts, List<AuditEntry> audit) {}

    private final AdminDao adminDao = new AdminDao();
    private final AuditDao auditDao = new AuditDao();
    private final Consumer<String> navigate;
    private List<ServiceOverview> lastOverview = List.of();

    private final JPanel heroChipHolder = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
    private final JLabel heroDate = new JLabel(" ");
    private final JLabel heroUpdated = new JLabel(" ");
    private final DashTile[] tiles = new DashTile[4];
    private final JLabel heroTitle = new JLabel(" ");
    private final JLabel heroSub = new JLabel(" ");
    private final JLabel activitySub = new JLabel(" ");
    private final GroupedBars chart = new GroupedBars();
    private final JPanel watchBox = transparent();
    private final RoundedPanel servicesCard = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
    private final JPanel serviceRows = transparent();
    private final JLabel accountsSub = new JLabel(" ");
    private final JPanel accountRows = transparent();
    private final JPanel auditRows = transparent();
    private final JLabel message = new JLabel(" ");

    /** Opens the edit page of a service ("Gérer →" in the services table). */
    private final Consumer<model.Service> openEditor;

    public AdminDashboardScreen(Consumer<String> navigate) { this(navigate, null); }

    /** @param openEditor opens the edit page of a service; null = "Gérer →" opens the Services page */
    public AdminDashboardScreen(Consumer<String> navigate, Consumer<model.Service> openEditor) {
        this.openEditor = openEditor;
        this.navigate = navigate;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        add(headerRow());
        add(Box.createVerticalStrut(20));
        add(hero());
        add(Box.createVerticalStrut(16));
        add(statsRow());
        add(Box.createVerticalStrut(16));
        add(twoColumns(activityCard(), watchCard(), 380, 0.62, 0.38));
        add(Box.createVerticalStrut(16));
        add(servicesCard());
        add(Box.createVerticalStrut(16));
        add(twoColumns(accountsCard(), auditCard(), 250, 0.5, 0.5));
        add(Box.createVerticalStrut(8));

        message.setFont(Theme.font(Font.PLAIN, 13));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(message);

        reload();
    }

    // =====================================================================
    // Layout
    // =====================================================================
    private JPanel headerRow() {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel left = transparent();
        left.add(label(LocalTime.now().getHour() < 18 ? I18n.t("Bonjour") : I18n.t("Bonsoir"), Theme.font(Font.PLAIN, 15), Theme.MUTED));
        left.add(Box.createVerticalStrut(4));
        left.add(label(I18n.t("Vue d'ensemble"), Theme.font(Font.BOLD, 30), Theme.DARK));   // large title, as on every page (no breadcrumb)
        row.add(left, BorderLayout.LINE_START);

        JButton export = button(I18n.t("Exporter le rapport"), false);
        JButton create = button(I18n.t("Créer un service"), true);
        export.addActionListener(e -> exportReport());
        create.addActionListener(e -> navigate.accept("services"));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
        right.setOpaque(false);
        right.add(export);
        right.add(create);
        row.add(right, BorderLayout.LINE_END);
        fixHeight(row, 66);
        return row;
    }

    private JPanel hero() {
        HeroPanel p = new HeroPanel();
        p.setLayout(new BorderLayout());
        p.setBorder(BorderFactory.createEmptyBorder(18, 28, 18, 28));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.setBorder(BorderFactory.createEmptyBorder(24, 30, 24, 30));
        fixHeight(p, 190);

        // a live headline (today's activity) instead of a slogan, and the two doors the administrator uses most
        JPanel left = transparent();
        left.add(label(Brand.shortName().toUpperCase(I18n.locale()) + " · " + I18n.t("PILOTAGE UNIVERSITAIRE"), Theme.font(Font.BOLD, 12), ON_DARK));
        left.add(Box.createVerticalStrut(10));
        heroTitle.setFont(Theme.font(Font.BOLD, 28));
        heroTitle.setForeground(Color.WHITE);
        heroTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        left.add(heroTitle);
        left.add(Box.createVerticalStrut(6));
        heroSub.setFont(Theme.BODY);
        heroSub.setForeground(ON_DARK);
        heroSub.setAlignmentX(Component.LEFT_ALIGNMENT);
        left.add(heroSub);
        left.add(Box.createVerticalStrut(16));
        JPanel doors = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        doors.setOpaque(false);
        doors.setAlignmentX(Component.LEFT_ALIGNMENT);
        doors.add(onHero(I18n.t("Voir le rapport"), () -> navigate.accept("reports")));
        doors.add(Box.createHorizontalStrut(10));
        doors.add(onHero(I18n.t("Gérer les services"), () -> navigate.accept("services")));
        left.add(doors);
        p.add(left, BorderLayout.LINE_START);

        JPanel right = transparent();
        heroChipHolder.setOpaque(false);
        heroChipHolder.setAlignmentX(Component.RIGHT_ALIGNMENT);
        heroChipHolder.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
        heroDate.setFont(Theme.font(Font.BOLD, 14));
        heroDate.setForeground(Color.WHITE);
        heroDate.setAlignmentX(Component.RIGHT_ALIGNMENT);
        heroUpdated.setFont(Theme.font(Font.PLAIN, 12));
        heroUpdated.setForeground(ON_DARK);
        heroUpdated.setAlignmentX(Component.RIGHT_ALIGNMENT);
        right.add(heroChipHolder);
        right.add(Box.createVerticalStrut(14));
        right.add(heroDate);
        right.add(Box.createVerticalStrut(4));
        right.add(heroUpdated);
        p.add(right, BorderLayout.LINE_END);
        return p;
    }

    private JPanel statsRow() {
        JPanel row = new JPanel(new GridLayout(1, 4, 16, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        tiles[0] = new DashTile(ApptParts.Glyph.CAL, Theme.PRIMARY, I18n.t("Aujourd'hui"), () -> navigate.accept("appointments"));
        tiles[1] = new DashTile(ApptParts.Glyph.PIN, Theme.ACCENT, I18n.t("Services actifs"), () -> navigate.accept("services"));
        tiles[2] = new DashTile(ApptParts.Glyph.PERSON, Theme.WARNING, I18n.t("Responsables"), () -> navigate.accept("managers"));
        tiles[3] = new DashTile(ApptParts.Glyph.CHECK, Theme.SUCCESS, I18n.t("Présence"), () -> navigate.accept("reports"));
        for (DashTile t : tiles) row.add(t);
        fixHeight(row, row.getPreferredSize().height);
        return row;
    }

    /** A white button on the coloured card. */
    private static JButton onHero(String text, Runnable click) {
        JButton b = Buttons.secondary(text);
        b.putClientProperty("FlatLaf.style", "arc: 12; borderWidth: 0; focusWidth: 0; background: #FFFFFF; foreground: "
                + String.format("#%06X", Theme.PRIMARY.getRGB() & 0xFFFFFF) + "; hoverBackground: #F2F2F7");
        b.setPreferredSize(new Dimension(b.getPreferredSize().width + 10, 40));
        b.addActionListener(e -> click.run());
        return b;
    }

    private static JPanel twoColumns(JComponent left, JComponent right, int height, double wl, double wr) {
        left.setPreferredSize(new Dimension((int) (wl * 100), height));
        right.setPreferredSize(new Dimension((int) (wr * 100), height));
        JPanel row = new JPanel(new GridBagLayout());
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        GridBagConstraints g = new GridBagConstraints();
        g.fill = GridBagConstraints.BOTH;
        g.weighty = 1;
        g.gridx = 0;
        g.weightx = wl;
        g.insets = new Insets(0, 0, 0, 8);
        row.add(left, g);
        g.gridx = 1;
        g.weightx = wr;
        g.insets = new Insets(0, 8, 0, 0);
        row.add(right, g);
        fixHeight(row, height);
        return row;
    }

    private static void fixHeight(JComponent c, int h) {
        c.setPreferredSize(new Dimension(100, h));
        c.setMinimumSize(new Dimension(0, h));
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
    }

    private RoundedPanel card() {
        RoundedPanel c = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
        c.setLayout(new RtlBoxLayout(c, BoxLayout.Y_AXIS));
        c.setBorder(BorderFactory.createEmptyBorder(20, 24, 18, 24));
        return c;
    }

    /** Title + subtitle on the left, a link on the right. */
    private JPanel head(String title, JLabel sub, String linkText, String target) {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel texts = transparent();
        texts.add(label(title, Theme.font(Font.BOLD, 20), Theme.DARK));
        sub.setFont(Theme.font(Font.PLAIN, 12));
        sub.setForeground(Theme.MUTED);
        sub.setAlignmentX(Component.LEFT_ALIGNMENT);
        texts.add(sub);
        row.add(texts, BorderLayout.LINE_START);
        if (!linkText.isEmpty()) row.add(link(linkText, () -> navigate.accept(target)), BorderLayout.LINE_END);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 50));
        return row;
    }

    private RoundedPanel activityCard() {
        RoundedPanel c = card();
        c.add(head(I18n.t("Activité des rendez-vous"), activitySub, I18n.t("Voir le rapport →"), "reports"));
        c.add(Box.createVerticalStrut(8));
        chart.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.add(chart);
        return c;
    }

    private RoundedPanel watchCard() {
        RoundedPanel c = card();
        c.add(head(I18n.t("À surveiller"), new JLabel(I18n.t("Continuité de service · aujourd'hui")), "", "dashboard"));
        c.add(Box.createVerticalStrut(12));
        c.add(watchBox);
        c.add(Box.createVerticalGlue());
        return c;
    }

    private RoundedPanel servicesCard() {
        servicesCard.setLayout(new RtlBoxLayout(servicesCard, BoxLayout.Y_AXIS));
        servicesCard.setBorder(BorderFactory.createEmptyBorder(20, 0, 8, 0));
        servicesCard.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.setBorder(BorderFactory.createEmptyBorder(0, 24, 12, 24));
        top.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel texts = transparent();
        texts.add(label(I18n.t("Les services de l'université"), Theme.font(Font.BOLD, 20), Theme.DARK));
        texts.add(label(I18n.t("Capacité du jour et responsables principaux"), Theme.font(Font.PLAIN, 12), Theme.MUTED));
        top.add(texts, BorderLayout.LINE_START);
        top.add(link(I18n.t("Gérer les services →"), () -> navigate.accept("services")), BorderLayout.LINE_END);
        top.setMaximumSize(new Dimension(Integer.MAX_VALUE, 62));
        servicesCard.add(top);

        servicesCard.add(serviceRow(true, I18n.t("SERVICE"), I18n.t("RESPONSABLE"), I18n.t("RDV DU JOUR"), null, I18n.t("ÉTAT"), I18n.t("ACTION"), 0, null, null));
        serviceRows.setAlignmentX(Component.LEFT_ALIGNMENT);
        servicesCard.add(serviceRows);
        return servicesCard;
    }

    private RoundedPanel accountsCard() {
        RoundedPanel c = card();
        c.add(head(I18n.t("Comptes et habilitations"), accountsSub, I18n.t("Tous les utilisateurs →"), "users"));
        c.add(Box.createVerticalStrut(10));
        accountRows.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.add(accountRows);
        return c;
    }

    private RoundedPanel auditCard() {
        RoundedPanel c = card();
        c.add(head(I18n.t("Dernières opérations"), new JLabel(I18n.t("Journal d'audit · tous les services")), I18n.t("Consulter →"), "audit"));
        c.add(Box.createVerticalStrut(10));
        auditRows.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.add(auditRows);
        return c;
    }

    // =====================================================================
    // Custom components
    // =====================================================================
    /** Two bars per day (booked / honored) with a small legend and a y axis. */
    private static class GroupedBars extends JComponent {
        private List<DayActivity> data = List.of();
        private int todayBooked;

        GroupedBars() {
            setPreferredSize(new Dimension(400, 260));
            setMinimumSize(new Dimension(200, 200));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        }

        void setData(List<DayActivity> d, int todayBooked) {
            this.data = d;
            this.todayBooked = todayBooked;
            repaint();
        }

        private static int niceTop(int max) {
            if (max <= 4) return 4;
            if (max <= 8) return 8;
            return ((max + 9) / 10) * 10;
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            int left = 38, right = 8, top = 34, bottom = 28;
            int plotW = w - left - right, plotH = Math.max(10, h - top - bottom);

            int max = 0;
            for (DayActivity d : data) max = Math.max(max, Math.max(d.booked(), d.honored()));
            int topVal = niceTop(max);

            // legend
            g2.setFont(Theme.font(Font.PLAIN, 12));
            FontMetrics fm = g2.getFontMetrics();
            int x = left;
            g2.setColor(Theme.PRIMARY);
            g2.fillRect(x, 8, 9, 9);
            g2.setColor(Theme.DARK);
            g2.drawString(I18n.t("Réservés"), x + 14, 17);
            x += 14 + fm.stringWidth(I18n.t("Réservés")) + 16;
            g2.setColor(BEIGE);
            g2.fillRect(x, 8, 9, 9);
            g2.setColor(Theme.DARK);
            g2.drawString(I18n.t("Honorés"), x + 14, 17);
            x += 14 + fm.stringWidth(I18n.t("Honorés")) + 18;
            g2.setColor(Theme.MUTED);
            g2.drawString(I18n.t("Aujourd'hui : ") + todayBooked + I18n.t(" réservés"), x, 17);

            // grid + y labels
            for (int k = 0; k <= 2; k++) {
                int val = topVal * k / 2;
                int y = top + plotH - (int) Math.round((double) val / topVal * plotH);
                g2.setColor(Theme.BORDER);
                g2.drawLine(left, y, w - right, y);
                g2.setColor(Theme.MUTED);
                String s = String.valueOf(val);
                g2.drawString(s, left - 8 - fm.stringWidth(s), y + 4);
            }

            int n = data.size();
            if (n == 0) {
                g2.dispose();
                return;
            }
            boolean none = data.stream().allMatch(d -> d.booked() == 0 && d.honored() == 0);
            if (none) {
                g2.setFont(Theme.font(Font.PLAIN, 14));
                g2.setColor(Theme.MUTED);
                String t = I18n.t("Aucun rendez-vous sur les 7 derniers jours");
                java.awt.FontMetrics em = g2.getFontMetrics();
                int tx = left + (plotW - em.stringWidth(t)) / 2, ty = top + plotH / 2;
                g2.setColor(Theme.SURFACE);                      // a clear patch so the grid line does not cross the text
                g2.fillRect(tx - 12, ty - em.getAscent() - 4, em.stringWidth(t) + 24, em.getHeight() + 8);
                g2.setColor(Theme.MUTED);
                g2.drawString(t, tx, ty);
                g2.setFont(Theme.font(Font.PLAIN, 12));
                fm = g2.getFontMetrics();
            }
            int slot = plotW / n;
            int bw = Math.max(6, Math.min(26, slot / 4));
            int gap = 4;
            for (int i = 0; i < n; i++) {
                DayActivity d = data.get(i);
                int x0 = left + i * slot + (slot - (2 * bw + gap)) / 2;
                drawBar(g2, x0, top + plotH, bw, d.booked(), topVal, plotH, Theme.PRIMARY);
                drawBar(g2, x0 + bw + gap, top + plotH, bw, d.honored(), topVal, plotH, BEIGE);
                String label = cap(d.day().format(DAY_LABEL()));
                g2.setColor(Theme.DARK);
                g2.drawString(label, left + i * slot + (slot - fm.stringWidth(label)) / 2, h - 8);
            }
            g2.dispose();
        }

        private static void drawBar(Graphics2D g2, int x, int base, int bw, int v, int topVal, int plotH, Color c) {
            int bh = v == 0 ? 3 : Math.max(4, (int) Math.round((double) v / topVal * plotH));
            g2.setColor(c);
            g2.fillRoundRect(x, base - bh, bw, bh, 5, 5);
        }
    }

    /** Round badge with the initials of a person. */
    private static class Avatar extends JComponent {
        private final String initials;

        Avatar(String name) {
            String[] parts = name.trim().split("\\s+");
            String a = parts[0].isEmpty() ? "?" : parts[0].substring(0, 1);
            String b = parts.length > 1 ? parts[parts.length - 1].substring(0, 1) : "";
            initials = (a + b).toUpperCase(I18n.locale());
            setPreferredSize(new Dimension(40, 40));
            setMaximumSize(new Dimension(40, 40));
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(Theme.SOFT);
            g2.fillOval(0, 0, getWidth(), getHeight());
            g2.setColor(Theme.DARK);
            g2.setFont(Theme.font(Font.BOLD, 13));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(initials, (getWidth() - fm.stringWidth(initials)) / 2,
                    Theme.baseline(fm, getHeight()));
            g2.dispose();
        }
    }

    // =====================================================================
    // Data
    // =====================================================================
    private void reload() {
        LocalDate d0 = LocalDate.now();
        new SwingWorker<Loaded, Void>() {
            @Override protected Loaded doInBackground() throws Exception {
                List<AuditEntry> audit;
                try {
                    audit = auditDao.latest(3);
                } catch (SQLException e) {
                    audit = List.of();      // the audit_log table may not exist yet
                }
                return new Loaded(
                        adminDao.appointmentsOn(d0), adminDao.appointmentsOn(d0.minusDays(1)),
                        adminDao.serviceCounts(), adminDao.countUsers(Role.MANAGER),
                        adminDao.countUsers(Role.STUDENT), adminDao.countInactiveUsers(),
                        adminDao.presenceRate(d0.minusDays(6), d0),
                        adminDao.activity(d0.minusDays(6), d0),
                        adminDao.servicesOverview(d0), adminDao.recentAccounts(3), audit);
            }
            @Override protected void done() {
                try {
                    show(get(), d0);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("Impossible de charger la vue d'ensemble."), true);
                }
            }
        }.execute();
    }

    private void show(Loaded l, LocalDate d0) {
        lastOverview = l.overview();
        int activeServices = l.services()[0], allServices = l.services()[1];

        // hero
        heroChipHolder.removeAll();
        heroChipHolder.add(new StatusChip(activeServices + (activeServices > 1 ? I18n.t(" services en ligne") : I18n.t(" service en ligne")),
                Theme.SURFACE, Theme.SUCCESS));
        heroDate.setText(cap(d0.format(LONG_DATE())));
        heroUpdated.setText(I18n.t("Actualisé à ") + LocalTime.now().format(HOUR) + I18n.t(" · Heure d'Oran"));
        heroChipHolder.revalidate();
        heroChipHolder.repaint();

        heroTitle.setText(l.today() == 0 ? I18n.t("Aucun rendez-vous aujourd'hui")
                : I18n.f("{0} rendez-vous aujourd'hui", l.today()));
        heroSub.setText(I18n.f("{0} services en ligne sur {1} · {2} comptes étudiants", activeServices, allServices, l.students()));

        // numbers
        int diff = l.today() - l.yesterday();
        tiles[0].set(String.valueOf(l.today()), (diff >= 0 ? "+" : "") + diff + I18n.t(" par rapport à hier"));
        tiles[1].set(activeServices + " / " + allServices, activeServices == allServices ? I18n.t("Tous les services sont ouverts")
                : (allServices - activeServices) + I18n.t(" service(s) désactivé(s)"));
        double perService = allServices == 0 ? 0 : (double) l.managers() / allServices;
        String per = perService == Math.rint(perService) ? String.valueOf((int) perService)
                : String.format(I18n.locale(), "%.1f", perService);
        tiles[2].set(String.valueOf(l.managers()), per + (perService > 1 ? I18n.t(" responsables par service") : I18n.t(" responsable par service")));
        tiles[3].set(l.presence() < 0 ? "—" : Math.round(l.presence() * 100) + " %", I18n.t("Sur les 7 derniers jours"));

        // chart
        LocalDate from = d0.minusDays(6);
        activitySub.setText(I18n.t("Tous les services · du ") + from.getDayOfMonth() + I18n.t(" au ")
                + d0.format(I18n.date("d MMMM yyyy")));
        chart.setData(l.activity(), l.today());

        buildWatch(l);
        buildServices(l.overview());
        accountsSub.setText(l.managers() + (l.managers() > 1 ? I18n.t(" responsables") : I18n.t(" responsable")) + " · "
                + String.format(I18n.locale(), "%,d", l.students()) + I18n.t(" comptes étudiants"));
        buildAccounts(l.accounts());
        buildAudit(l.audit());
        revalidate();
        repaint();
    }

    // ---------- "À surveiller" ----------
    private void buildWatch(Loaded l) {
        watchBox.removeAll();
        int shown = 0;

        List<ServiceOverview> busy = new ArrayList<>(l.overview());
        busy.removeIf(s -> !s.active() || s.capacity() == 0 || 100.0 * s.booked() / s.capacity() < 80);
        busy.sort(Comparator.comparingDouble((ServiceOverview s) -> (double) s.booked() / s.capacity()).reversed());
        for (ServiceOverview s : busy) {
            if (shown >= 2) break;
            int pct = (int) Math.round(100.0 * s.booked() / s.capacity());
            int free = Math.max(0, s.capacity() - s.booked());
            watchBox.add(alertBox(s.name() + I18n.t(" : forte demande"),
                    pct + I18n.t(" % de capacité réservée. ") + free + (free > 1 ? I18n.t(" places restantes.") : I18n.t(" place restante.")),
                    I18n.t("Ajuster la capacité →"), "services"));
            watchBox.add(Box.createVerticalStrut(10));
            shown++;
        }
        for (ServiceOverview s : l.overview()) {
            if (shown >= 2) break;
            if (s.active() && s.manager() == null) {
                watchBox.add(alertBox(s.name() + I18n.t(" : sans responsable"),
                        I18n.t("Aucun responsable actif n'est affecté à ce service."), I18n.t("Affecter un responsable →"), "managers"));
                watchBox.add(Box.createVerticalStrut(10));
                shown++;
            }
        }
        if (l.inactive() > 0) {
            JPanel row = new JPanel(new BorderLayout());
            row.setOpaque(false);
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            JPanel texts = transparent();
            texts.add(label(l.inactive() + (l.inactive() > 1 ? I18n.t(" comptes désactivés") : I18n.t(" compte désactivé")),
                    Theme.font(Font.BOLD, 13), Theme.DARK));
            texts.add(label(I18n.t("Comptes sans accès au portail"), Theme.font(Font.PLAIN, 12), Theme.MUTED));
            row.add(texts, BorderLayout.LINE_START);
            row.add(link(I18n.t("Examiner"), () -> navigate.accept("users")), BorderLayout.LINE_END);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
            watchBox.add(row);
            watchBox.add(Box.createVerticalStrut(10));
            shown++;
        }
        if (shown == 0) {                                       // all is well: say so clearly
            RoundedPanel ok = new RoundedPanel(14, Theme.SUCCESS_BG, null);
            ok.setLayout(new BorderLayout(12, 0));
            ok.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
            ok.setAlignmentX(Component.LEFT_ALIGNMENT);
            ApptParts.Glyph g = new ApptParts.Glyph(ApptParts.Glyph.CHECK);
            g.color = Theme.SUCCESS;
            ok.add(new JLabel(g), BorderLayout.LINE_START);
            JPanel t = transparent();
            t.add(label(I18n.t("Tout fonctionne normalement"), Theme.font(Font.BOLD, 14), Theme.SUCCESS));
            t.add(label(I18n.t("Aucune alerte pour le moment."), Theme.font(Font.PLAIN, 12), Theme.DARK));
            ok.add(t, BorderLayout.CENTER);
            ok.setMaximumSize(new Dimension(Integer.MAX_VALUE, ok.getPreferredSize().height));
            watchBox.add(ok);
            watchBox.add(Box.createVerticalStrut(14));
        }
        // the checks behind it, one line each
        long noManager = l.overview().stream().filter(x -> x.active() && x.manager() == null).count();
        long full = l.overview().stream().filter(x -> x.active() && x.capacity() > 0 && 100.0 * x.booked() / x.capacity() >= 80).count();
        long closed = l.overview().stream().filter(x -> !x.active()).count();
        watchBox.add(label(I18n.t("CONTRÔLES"), Theme.font(Font.BOLD, 11), Theme.MUTED));
        watchBox.add(Box.createVerticalStrut(8));
        watchBox.add(check(noManager == 0, I18n.t("Chaque service a un responsable"), I18n.f("{0} service(s) sans responsable", noManager)));
        watchBox.add(check(full == 0, I18n.t("Aucun service saturé aujourd'hui"), I18n.f("{0} service(s) à plus de 80 %", full)));
        watchBox.add(check(closed == 0, I18n.t("Tous les services sont ouverts"), I18n.f("{0} service(s) fermé(s)", closed)));
        watchBox.add(check(l.inactive() == 0, I18n.t("Aucun compte désactivé"), I18n.f("{0} compte(s) désactivé(s)", l.inactive())));
        watchBox.add(check(true, I18n.t("Portail et base de données opérationnels"), ""));
    }

    /** One line of the checks: a green tick when it is fine, an orange dot and the problem otherwise. */
    private static JComponent check(boolean fine, String okText, String problem) {
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        ApptParts.Glyph g = new ApptParts.Glyph(fine ? ApptParts.Glyph.CHECK : ApptParts.Glyph.CLOCK);
        g.color = fine ? Theme.SUCCESS : Theme.WARNING;
        row.add(new JLabel(g), BorderLayout.LINE_START);
        row.add(label(fine ? okText : problem, Theme.font(fine ? Font.PLAIN : Font.BOLD, 13), fine ? Theme.DARK : Theme.WARNING),
                BorderLayout.CENTER);
        row.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private JPanel alertBox(String title, String text, String linkText, String target) {
        RoundedPanel box = new RoundedPanel(12, Theme.CREAM, Theme.BORDER);
        box.setLayout(new RtlBoxLayout(box, BoxLayout.Y_AXIS));
        box.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        box.add(label(title, Theme.font(Font.BOLD, 14), Theme.DARK));
        box.add(Box.createVerticalStrut(4));
        box.add(label(text, Theme.font(Font.PLAIN, 13), Theme.MUTED));
        box.add(Box.createVerticalStrut(6));
        JLabel link = link(linkText, () -> navigate.accept(target));
        link.setAlignmentX(Component.LEFT_ALIGNMENT);
        box.add(link);
        box.setMaximumSize(new Dimension(Integer.MAX_VALUE, box.getPreferredSize().height));
        return box;
    }

    // ---------- Services table ----------
    private void buildServices(List<ServiceOverview> list) {
        serviceRows.removeAll();
        for (ServiceOverview s : list) {
            int pct = s.capacity() == 0 ? 0 : (int) Math.round(100.0 * s.booked() / s.capacity());
            String rdv = s.capacity() == 0 ? "—" : s.booked() + " / " + s.capacity();
            serviceRows.add(serviceRow(false, s.name(), s.manager() == null ? I18n.t("Non affecté") : s.manager(), rdv,
                    s.capacity() == 0 ? null : String.valueOf(pct), s.active() ? I18n.t("Actif") : I18n.t("Inactif"), I18n.t("Gérer →"),
                    s.capacity() == 0 ? 0 : (double) s.booked() / s.capacity(), s.manager() == null ? RED : null, s));
        }
        serviceRows.revalidate();
        servicesCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, servicesCard.getPreferredSize().height));
    }

    private static final int[] COL_W = {240, 190, 120, 260, 100, 100};

    /** "Gérer →": straight to the edit page of that service (the menu shows "Services" as the current page). */
    private void manage(ServiceOverview s) {
        if (openEditor == null || s == null) {
            navigate.accept("services");
            return;
        }
        new javax.swing.SwingWorker<model.Service, Void>() {
            @Override protected model.Service doInBackground() throws Exception { return new dao.ServiceDao().findById(s.id()); }
            @Override protected void done() {
                try {
                    model.Service service = get();
                    navigate.accept("services");
                    if (service != null) openEditor.accept(service);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    navigate.accept("services");
                }
            }
        }.execute();
    }

    /** One row of the services table (also used for the header row). */
    private JPanel serviceRow(boolean header, String service, String manager, String rdv, String pct,
                              String state, String action, double ratio, Color managerColor, ServiceOverview s) {
        JPanel row = new JPanel(new Columns(COL_W, 12));      // same columns on every row, whatever the text
        row.setOpaque(true);
        row.setBackground(header ? (Theme.isDark() ? Theme.SOFT : Theme.CREAM) : Theme.SURFACE);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(0, 24, 0, 24)));
        int h = header ? 38 : 56;
        fixHeight(row, h);

        Font f = header ? Theme.font(Font.BOLD, 11) : Theme.font(Font.PLAIN, 14);
        Color c = header ? Theme.MUTED : Theme.DARK;
        JComponent[] cells = new JComponent[6];
        cells[0] = header ? label(service, f, c) : label(I18n.data(service), Theme.font(Font.BOLD, 14), c);
        if (!header && s != null && cells[0] instanceof JLabel name) {             // icon + service name
            name.setIcon(ServiceIcon.forService(s.id(), s.name(), 18, null));
            name.setIconTextGap(8);
        }
        cells[1] = label(manager, f, managerColor != null && !header ? managerColor : c);
        cells[2] = label(rdv, f, c);
        if (header) {
            cells[3] = label(I18n.t("OCCUPATION"), f, c);
            cells[4] = label(state, f, c);
            cells[5] = label(action, f, c);
        } else {
            JPanel occ = new JPanel(new BorderLayout(10, 0));
            occ.setOpaque(false);
            ProgressBar bar = new ProgressBar(8);
            bar.setRatio(ratio);
            bar.setFill(ratio >= 0.9 ? RED : ratio >= 0.8 ? Theme.ACCENT : Theme.PRIMARY);
            JPanel barBox = new JPanel(new GridBagLayout());
            barBox.setOpaque(false);
            GridBagConstraints gb = new GridBagConstraints();
            gb.fill = GridBagConstraints.HORIZONTAL;
            gb.weightx = 1;
            barBox.add(bar, gb);
            occ.add(barBox, BorderLayout.CENTER);
            JLabel p = label(pct == null ? "—" : pct + " %", Theme.font(Font.PLAIN, 13), Theme.DARK);
            p.setPreferredSize(new Dimension(46, 20));
            occ.add(p, BorderLayout.LINE_END);
            cells[3] = occ;
            cells[4] = s.active() ? new StatusChip(I18n.t("Actif"), Theme.SUCCESS_BG, Theme.SUCCESS)
                                  : new StatusChip(I18n.t("Inactif"), Theme.NEUTRAL_BG, Theme.MUTED);
            cells[5] = link(action, () -> manage(s));
        }
        for (int i = 0; i < 6; i++) {
            JPanel cell = new JPanel(new GridBagLayout());
            cell.setOpaque(false);
            GridBagConstraints gc = new GridBagConstraints();
            gc.anchor = GridBagConstraints.LINE_START;
            gc.fill = i == 3 ? GridBagConstraints.HORIZONTAL : GridBagConstraints.NONE;
            gc.weightx = 1;
            cell.add(cells[i], gc);
            row.add(cell);
        }
        if (!header && s != null) {                            // the row lights up under the mouse
            row.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mouseEntered(java.awt.event.MouseEvent e) { row.setBackground(Theme.HOVER); }
                @Override public void mouseExited(java.awt.event.MouseEvent e) {
                    if (row.getMousePosition(true) == null) row.setBackground(Theme.SURFACE);
                }
            });
        }
        return row;
    }

    /**
     * Lays the cells of a table row side by side, each column taking a fixed share of the width
     * (its weight). Unlike GridBagLayout it never looks at the cells' own sizes, so all rows line up.
     */
    private static final class Columns implements java.awt.LayoutManager {
        private final int[] weights;
        private final int gap;

        Columns(int[] weights, int gap) {
            this.weights = weights;
            this.gap = gap;
        }

        @Override public void addLayoutComponent(String name, Component c) { }
        @Override public void removeLayoutComponent(Component c) { }
        @Override public Dimension preferredLayoutSize(java.awt.Container p) {
            Insets in = p.getInsets();
            int h = 0;
            for (Component c : p.getComponents()) h = Math.max(h, c.getPreferredSize().height);
            return new Dimension(400 + in.left + in.right, h + in.top + in.bottom);
        }
        @Override public Dimension minimumLayoutSize(java.awt.Container p) { return preferredLayoutSize(p); }
        @Override public void layoutContainer(java.awt.Container p) {
            Insets in = p.getInsets();
            int n = Math.min(weights.length, p.getComponentCount());
            int total = 0;
            for (int i = 0; i < n; i++) total += weights[i];
            int w = p.getWidth() - in.left - in.right - gap * (n - 1), h = p.getHeight() - in.top - in.bottom;
            boolean rtl = !p.getComponentOrientation().isLeftToRight();
            int x = 0;
            for (int i = 0; i < n; i++) {
                int cw = i == n - 1 ? Math.max(0, w - x) : w * weights[i] / total;   // the last one takes the rest
                int left = rtl ? p.getWidth() - in.right - (x + gap * i) - cw : in.left + x + gap * i;
                p.getComponent(i).setBounds(left, in.top, cw, h);
                x += cw;
            }
        }
    }

    // ---------- Accounts and audit ----------
    private void buildAccounts(List<AccountRow> list) {
        accountRows.removeAll();
        if (list.isEmpty()) {
            accountRows.add(label(I18n.t("Aucun compte pour le moment."), Theme.BODY, Theme.MUTED));
        }
        for (AccountRow a : list) {
            JPanel row = new JPanel(new BorderLayout(12, 0));
            row.setOpaque(false);
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            row.add(new Avatar(a.fullName()), BorderLayout.LINE_START);
            JPanel texts = transparent();
            texts.add(label(a.fullName(), Theme.font(Font.BOLD, 14), Theme.DARK));
            texts.add(label(a.detail(), Theme.font(Font.PLAIN, 12), Theme.MUTED));
            row.add(texts, BorderLayout.CENTER);
            JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 8));
            right.setOpaque(false);
            right.add(a.active() ? new StatusChip(I18n.t("Actif"), Theme.SUCCESS_BG, Theme.SUCCESS)
                                 : new StatusChip(I18n.t("Désactivé"), Theme.ERROR_BG, RED));
            right.add(link(I18n.t("Gérer"), () -> navigate.accept("users")));
            row.add(right, BorderLayout.LINE_END);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
            accountRows.add(row);
            accountRows.add(Box.createVerticalStrut(8));
        }
    }

    private void buildAudit(List<AuditEntry> list) {
        auditRows.removeAll();
        if (list.isEmpty()) {
            auditRows.add(label(I18n.t("Aucune opération enregistrée pour le moment."), Theme.BODY, Theme.MUTED));
        }
        for (AuditEntry e : list) {
            JPanel row = new JPanel(new BorderLayout(14, 0));
            row.setOpaque(false);
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            JLabel time = label(e.when().format(AUDIT_TIME), Theme.font(Font.PLAIN, 12), Theme.MUTED);
            time.setPreferredSize(new Dimension(48, 20));
            time.setVerticalAlignment(JLabel.TOP);
            row.add(time, BorderLayout.LINE_START);
            JPanel texts = transparent();
            texts.add(label(e.action(), Theme.font(Font.BOLD, 13), Theme.DARK));
            texts.add(label(e.userName(), Theme.font(Font.PLAIN, 12), Theme.MUTED));
            row.add(texts, BorderLayout.CENTER);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 50));
            auditRows.add(row);
            auditRows.add(Box.createVerticalStrut(10));
        }
    }

    // ---------- Export ----------
    private void exportReport() {
        if (lastOverview.isEmpty()) {
            setMessage(I18n.t("Rien à exporter pour le moment."), true);
            return;
        }
        JFileChooser fc = new JFileChooser();
        fc.setSelectedFile(new File("rapport-services-" + LocalDate.now() + ".csv"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        try (BufferedWriter w = Files.newBufferedWriter(f.toPath(), StandardCharsets.UTF_8)) {
            w.write('\uFEFF');
            w.write(I18n.t("Service;Responsable;RDV du jour;Capacité du jour;Occupation;État\n"));
            for (ServiceOverview s : lastOverview) {
                String occ = s.capacity() == 0 ? "" : Math.round(100.0 * s.booked() / s.capacity()) + " %";
                w.write(String.join(";", csv(s.name()), csv(s.manager()), String.valueOf(s.booked()),
                        String.valueOf(s.capacity()), csv(occ), csv(s.active() ? I18n.t("Actif") : I18n.t("Inactif"))));
                w.write("\n");
            }
            setMessage(I18n.t("Rapport exporté : ") + f.getName(), false);
        } catch (IOException ex) {
            ex.printStackTrace();
            setMessage(I18n.t("L'export a échoué."), true);
        }
    }

    private static String csv(String s) {
        return s == null ? "" : "\"" + s.replace("\"", "\"\"") + "\"";
    }

    // ---------- Helpers ----------
    private static JPanel transparent() {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        return p;
    }

    private static JPanel divider() {
        JPanel d = new JPanel();
        d.setBackground(Theme.BORDER);
        d.setAlignmentX(Component.LEFT_ALIGNMENT);
        d.setPreferredSize(new Dimension(100, 1));
        d.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        return d;
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private static JLabel link(String text, Runnable click) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.font(Font.BOLD, 13));
        l.setForeground(Theme.DARK);
        l.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        l.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { click.run(); }
        });
        return l;
    }

    private static JButton button(String text, boolean primary) {
        JButton b = primary ? Buttons.primary(text) : Buttons.secondary(text);   // the app's shared styles
        b.setPreferredSize(new Dimension(b.getPreferredSize().width, 42));
        return b;
    }

    private static String cap(String s) {
        return s == null || s.isEmpty() ? s : s.substring(0, 1).toUpperCase(I18n.locale()) + s.substring(1);
    }

    private void setMessage(String text, boolean error) {
        message.setText(text);
        message.setForeground(error ? RED : Theme.SUCCESS);
    }
}