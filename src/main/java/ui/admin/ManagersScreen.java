package ui.admin;

import ui.common.DashTile;
import ui.common.ApptParts;
import ui.common.Hero;
import dao.AdminDao;
import dao.AdminDao.ManagerRow;
import dao.AuditDao;
import model.Service;
import model.User;
import ui.common.AvatarView;
import ui.common.Avatars;
import ui.common.Buttons;
import ui.common.FitPanel;
import ui.common.I18n;
import ui.common.PageHeader;
import ui.common.RoundedPanel;
import ui.common.RtlBoxLayout;
import ui.common.ServiceIcon;
import ui.common.StatusChip;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Administrator screen "Affectation des responsables", as a board: one card per service with its
 * managers (photo, name, e-mail). A service without a manager stands out in amber and can be given one
 * right on its card; a service that has one can receive another one ("+ Affecter un responsable").
 * Above, how well the services are covered; below, the active managers who have no service yet.
 * Every assignment is written to the audit log, and moving the only manager of a service asks first.
 */
public class ManagersScreen extends JPanel {
    private record Loaded(List<Service> services, List<ManagerRow> managers, java.util.Map<Integer, Figures> figures,
                          String departmentName, int students) {}
    /** One service's live figures (department manager only). */
    private record Figures(int today, int toConfirm, int newRequests, int week, model.Appointment next) {}
    private java.util.Map<Integer, Figures> figures = java.util.Map.of();
    private final JLabel heroTitle = new JLabel(" ");
    private final JLabel heroSub = new JLabel(" ");

    private final User admin;
    private final Consumer<String> navigate;
    private final AdminDao adminDao = new AdminDao();
    private final AuditDao auditDao = new AuditDao();

    private List<Service> services = List.of();
    private List<ManagerRow> managers = List.of();

    private final JPanel stats = new FitPanel(new GridLayout(1, 3, 12, 0));
    private final JLabel message = new JLabel(" ");
    private final JPanel board = new FitPanel(new GridLayout(0, 2, 16, 16));
    private final JPanel waiting = new FitPanel(new FlowLayout(FlowLayout.LEADING, 10, 8));
    private final javax.swing.JTextField search = new javax.swing.JTextField();
    private final JLabel count = new JLabel(" ");
    private int filter;                                  // 0 all, 1 without a manager, 2 closed
    private ui.common.Segmented filters;

    /** Department manager: only the department's services, and the managers who are free or already in them. */
    private final Integer department;
    private final Consumer<Service> openService;          // "Ouvrir ce service" on each card (department manager)

    public ManagersScreen(User admin, Consumer<String> navigate) { this(admin, navigate, null, null); }

    public ManagersScreen(User admin, Consumer<String> navigate, Integer department, Consumer<Service> openService) {
        this.admin = admin;
        this.navigate = navigate;
        this.department = department;
        this.openService = openService;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 28, 40));

        add(header());
        add(Box.createVerticalStrut(20));
        stats.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(stats);
        add(Box.createVerticalStrut(10));
        message.setFont(Theme.font(Font.PLAIN, 13));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(message);
        add(Box.createVerticalStrut(6));
        add(toolbar());
        add(Box.createVerticalStrut(16));
        board.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(board);
        add(Box.createVerticalStrut(20));
        // the managers who wait for a service, in their own card
        RoundedPanel waitCard = new RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        waitCard.setLayout(new RtlBoxLayout(waitCard, BoxLayout.Y_AXIS));
        waitCard.setBorder(BorderFactory.createEmptyBorder(20, 22, 18, 22));
        waitCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        waitCard.add(label(I18n.t("Responsables sans service"), Theme.font(Font.BOLD, 17), Theme.DARK));
        waitCard.add(Box.createVerticalStrut(2));
        waitCard.add(label(I18n.t("Comptes responsables actifs qui n'ont pas encore de service : affectez-les depuis la carte d'un service."),
                Theme.font(Font.PLAIN, 13), Theme.MUTED));
        waitCard.add(Box.createVerticalStrut(8));
        waiting.setAlignmentX(Component.LEFT_ALIGNMENT);
        waitCard.add(waiting);
        add(waitCard);
        add(Box.createVerticalGlue());

        reload();
    }

    // =====================================================================
    // Header and figures
    // =====================================================================
    private JComponent header() {
        JPanel row = new JPanel(new BorderLayout(20, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(department != null
                ? new PageHeader(I18n.t("Mon département / Services"), I18n.t("Services du département"),
                        I18n.t("Les services de votre département, leurs responsables et leur affectation."))
                : new PageHeader(I18n.t("Administration / Responsables"), I18n.t("Affectation des responsables"),
                        I18n.t("Attribuez un responsable à chaque service universitaire.")), BorderLayout.CENTER);
        if (department != null) {                         // a home page: the department in a blue card
            Hero hero = new Hero();
            JPanel words = new JPanel();
            words.setOpaque(false);
            words.setLayout(new RtlBoxLayout(words, BoxLayout.Y_AXIS));
            words.add(label(I18n.t("MON DÉPARTEMENT"), Theme.font(Font.BOLD, 12), new Color(255, 255, 255, 200)));
            words.add(Box.createVerticalStrut(8));
            heroTitle.setFont(Theme.font(Font.BOLD, 28));
            heroTitle.setForeground(Color.WHITE);
            heroTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
            words.add(heroTitle);
            words.add(Box.createVerticalStrut(6));
            heroSub.setFont(Theme.font(Font.PLAIN, 14));
            heroSub.setForeground(new Color(255, 255, 255, 225));
            heroSub.setAlignmentX(Component.LEFT_ALIGNMENT);
            words.add(heroSub);
            hero.add(words, BorderLayout.CENTER);
            JLabel date = label(java.time.LocalDate.now().format(I18n.date("EEEE d MMMM")), Theme.font(Font.BOLD, 13), Color.WHITE);
            JPanel end = new JPanel(new BorderLayout());
            end.setOpaque(false);
            end.add(date, BorderLayout.NORTH);
            hero.add(end, BorderLayout.LINE_END);
            hero.setMaximumSize(new Dimension(Integer.MAX_VALUE, hero.getPreferredSize().height + 10));
            return hero;
        }
        JButton create = Buttons.secondary(I18n.t("Créer un compte responsable"));
        create.setPreferredSize(new Dimension(create.getPreferredSize().width + 8, 42));
        create.addActionListener(e -> navigate.accept("users"));
        JPanel end = new JPanel(new java.awt.GridBagLayout());
        end.setOpaque(false);
        end.add(create);
        row.add(end, BorderLayout.LINE_END);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private void fillStats() {
        int activeServices = 0, covered = 0, activeManagers = 0, unassigned = 0;
        for (Service s : services) {
            if (!s.active()) continue;
            activeServices++;
            if (!managersOf(s).isEmpty()) covered++;
        }
        for (ManagerRow m : managers) {
            if (!m.active()) continue;
            activeManagers++;
            if (m.serviceId() == null) unassigned++;
        }
        stats.removeAll();
        String coverLine = covered == activeServices ? I18n.t("chaque service a un responsable")
                : I18n.f("{0} sans responsable", activeServices - covered);
        if (department != null) {
            int today = 0, confirm = 0, requests = 0;
            for (Figures f : figures.values()) {
                today += f.today();
                confirm += f.toConfirm();
                requests += f.newRequests();
            }
            stats.setLayout(new GridLayout(1, 4, 16, 0));
            stats.add(new DashTile(ApptParts.Glyph.CAL, Theme.PRIMARY, I18n.t("Aujourd'hui"), null)
                    .set(String.valueOf(today), I18n.t("rendez-vous dans le département")));
            stats.add(new DashTile(ApptParts.Glyph.CLOCK, Theme.WARNING, I18n.t("À confirmer"), null)
                    .set(String.valueOf(confirm), confirm == 0 ? I18n.t("rien en attente") : I18n.t("demandes de rendez-vous")));
            stats.add(new DashTile(ApptParts.Glyph.DOC, Theme.ACCENT, I18n.t("Nouvelles demandes"), null)
                    .set(String.valueOf(requests), requests == 0 ? I18n.t("tout est lu") : I18n.t("demandes écrites à lire")));
            stats.add(new DashTile(ApptParts.Glyph.PERSON, covered < activeServices ? Theme.ERROR : Theme.SUCCESS,
                    I18n.t("Services couverts"), null).set(covered + " / " + activeServices, coverLine));
        } else {
            stats.setLayout(new GridLayout(1, 3, 16, 0));
            stats.add(new DashTile(ApptParts.Glyph.CHECK, covered < activeServices ? Theme.ERROR : Theme.SUCCESS,
                    I18n.t("Services couverts"), null).set(covered + " / " + activeServices, coverLine));
            stats.add(new DashTile(ApptParts.Glyph.PERSON, Theme.PRIMARY, I18n.t("Responsables actifs"), null)
                    .set(String.valueOf(activeManagers), I18n.t("comptes qui peuvent gérer un service")));
            stats.add(new DashTile(ApptParts.Glyph.CLOCK, unassigned > 0 ? Theme.WARNING : Theme.MUTED, I18n.t("Sans service"), null)
                    .set(String.valueOf(unassigned), unassigned == 0 ? I18n.t("tous sont affectés") : I18n.t("en attente d'une affectation")));
        }
        stats.revalidate();
    }

    private static JComponent tile(String title, String value, String note, boolean warn) {
        RoundedPanel t = new RoundedPanel(14, warn ? Theme.WARNING_BG : Theme.SURFACE, warn ? Theme.WARNING : Theme.BORDER);
        t.setLayout(new RtlBoxLayout(t, BoxLayout.Y_AXIS));
        t.setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));
        t.add(label(title, Theme.font(Font.PLAIN, 12), warn ? Theme.WARNING : Theme.MUTED));
        t.add(Box.createVerticalStrut(4));
        t.add(label(value, Theme.font(Font.BOLD, 24), Theme.DARK));
        t.add(Box.createVerticalStrut(2));
        t.add(label(note, Theme.font(Font.PLAIN, 12), warn ? Theme.WARNING : Theme.MUTED));
        t.getAccessibleContext().setAccessibleName(title + " : " + value + ", " + note);
        return t;
    }

    // =====================================================================
    // Board
    // =====================================================================
    private List<ManagerRow> managersOf(Service s) {
        List<ManagerRow> list = new ArrayList<>();
        for (ManagerRow m : managers) {
            if (m.active() && m.serviceId() != null && m.serviceId() == s.id()) list.add(m);
        }
        return list;
    }

    /** Active managers who could be given this service (not already in it). */
    private List<ManagerRow> candidatesFor(Service s) {
        List<ManagerRow> list = new ArrayList<>();
        for (ManagerRow m : managers) {
            if (m.active() && (m.serviceId() == null || m.serviceId() != s.id())) list.add(m);
        }
        list.sort((a, b) -> Boolean.compare(a.serviceId() != null, b.serviceId() != null));   // free ones first
        return list;
    }

    /** Search (a service or a manager) and "Tous | Sans responsable | Fermés". */
    private JComponent toolbar() {
        JPanel bar = new JPanel(new BorderLayout(12, 0));
        bar.setOpaque(false);
        bar.setAlignmentX(Component.LEFT_ALIGNMENT);
        search.putClientProperty("JTextField.placeholderText", I18n.t("Rechercher un service ou un responsable…"));
        search.putClientProperty("JTextField.showClearButton", true);
        search.setPreferredSize(new Dimension(320, 40));
        search.getAccessibleContext().setAccessibleName(I18n.t("Rechercher un service ou un responsable…"));
        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { fillBoard(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { fillBoard(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { fillBoard(); }
        });
        filters = new ui.common.Segmented(new String[]{I18n.t("Tous"), I18n.t("Sans responsable"), I18n.t("Fermés")}, 0, k -> {
            filter = k;
            fillBoard();
        });
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        left.setOpaque(false);
        left.add(search);
        left.add(Box.createHorizontalStrut(12));
        left.add(filters);
        bar.add(left, BorderLayout.LINE_START);
        count.setFont(Theme.font(Font.PLAIN, 13));
        count.setForeground(Theme.MUTED);
        bar.add(count, BorderLayout.LINE_END);
        bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        return bar;
    }

    private void fillBoard() {
        board.removeAll();
        if (services.isEmpty() && department != null) {
            board.add(label(I18n.t("Aucun service dans votre département pour le moment : l'administrateur doit y ajouter des services."),
                    Theme.font(Font.PLAIN, 14), Theme.MUTED));
        }
        String q = search.getText().strip().toLowerCase(I18n.locale());
        int shown = 0;
        for (Service s : services) {
            List<ManagerRow> mine = managersOf(s);
            if (filter == 1 && !(s.active() && mine.isEmpty()) || filter == 2 && s.active()) continue;
            StringBuilder hay = new StringBuilder(s.name() + " " + I18n.data(s.name()));
            for (ManagerRow m : mine) hay.append(' ').append(m.fullName()).append(' ').append(m.email());
            if (!q.isEmpty() && !hay.toString().toLowerCase(I18n.locale()).contains(q)) continue;
            board.add(serviceCard(s));
            shown++;
        }
        count.setText(shown == services.size() ? I18n.f("{0} services", services.size()) : I18n.f("{0} sur {1} services", shown, services.size()));
        if (shown == 0 && !services.isEmpty()) board.add(label(I18n.t("Aucun service ne correspond."), Theme.font(Font.PLAIN, 14), Theme.MUTED));
        board.revalidate();
        board.repaint();
    }

    private JComponent serviceCard(Service s) {
        List<ManagerRow> mine = managersOf(s);
        boolean empty = mine.isEmpty() && s.active();
        RoundedPanel card = new RoundedPanel(18, empty ? Theme.WARNING_BG : Theme.SURFACE, empty ? Theme.WARNING : Theme.BORDER);
        card.setLayout(new RtlBoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        if (!empty) card.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseEntered(java.awt.event.MouseEvent e) { card.setBorderColor(Theme.ACCENT); }
            @Override public void mouseExited(java.awt.event.MouseEvent e) {
                if (card.getMousePosition(true) == null) card.setBorderColor(Theme.BORDER);
            }
        });

        // service name with its icon (and "Inactif" when the service is closed)
        JPanel head = new JPanel(new BorderLayout(10, 0));
        head.setOpaque(false);
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel name = new JLabel(I18n.data(s.name()), ServiceIcon.of(s, 22, null), JLabel.LEADING);
        name.setIconTextGap(10);
        name.setFont(Theme.font(Font.BOLD, 16));
        name.setForeground(Theme.DARK);
        head.add(name, BorderLayout.CENTER);
        if (!s.active()) {
            JPanel chip = new JPanel(new java.awt.GridBagLayout());
            chip.setOpaque(false);
            chip.add(new StatusChip(I18n.t("Inactif"), Theme.ERROR_BG, Theme.ERROR));
            head.add(chip, BorderLayout.LINE_END);
        }
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, head.getPreferredSize().height));
        card.add(head);
        card.add(Box.createVerticalStrut(14));

        // its managers, or the warning
        if (mine.isEmpty()) {
            card.add(label("<html><div" + I18n.htmlAlign() + " style='width:" + (300 * 3 / 4) + "px'>"
                    + (s.active() ? I18n.t("Aucun responsable : les rendez-vous et les demandes de ce service ne sont pas traités.")
                                  : I18n.t("Aucun responsable (service inactif)."))
                    + "</div></html>", Theme.font(Font.PLAIN, 13), s.active() ? Theme.WARNING : Theme.MUTED));
        }
        for (ManagerRow m : mine) {
            card.add(person(m));
            card.add(Box.createVerticalStrut(8));
        }
        Figures f = figures.get(s.id());
        if (department != null && f != null) {                // today's work in this service, at a glance
            card.add(Box.createVerticalStrut(6));
            JPanel nums = new JPanel(new GridLayout(1, 3, 8, 0));
            nums.setOpaque(false);
            nums.setAlignmentX(Component.LEFT_ALIGNMENT);
            nums.add(mini(String.valueOf(f.today()), I18n.t("aujourd'hui"), Theme.DARK));
            nums.add(mini(String.valueOf(f.toConfirm()), I18n.t("à confirmer"), f.toConfirm() > 0 ? Theme.WARNING : Theme.DARK));
            nums.add(mini(String.valueOf(f.newRequests()), I18n.t("demandes"), f.newRequests() > 0 ? Theme.PRIMARY_TEXT : Theme.DARK));
            nums.setMaximumSize(new Dimension(Integer.MAX_VALUE, nums.getPreferredSize().height));
            card.add(nums);
            card.add(Box.createVerticalStrut(10));
            model.Appointment n = f.next();
            card.add(label(n == null ? I18n.t("Aucun rendez-vous à venir")
                    : I18n.f("Prochain : {0} à {1} · {2}", ApptParts.relative(n.date()),
                            n.startTime().toString(), n.studentName()), Theme.font(Font.PLAIN, 12), Theme.MUTED));
        }
        card.add(Box.createVerticalStrut(12));
        card.add(Box.createVerticalGlue());

        if (openService != null) {                        // department manager: work on this service
            JButton open = Buttons.primary(I18n.t("Ouvrir ce service →"));
            open.setAlignmentX(Component.LEFT_ALIGNMENT);
            open.setPreferredSize(new Dimension(open.getPreferredSize().width + 8, 38));
            open.setMaximumSize(open.getPreferredSize());
            open.addActionListener(e -> openService.accept(s));
            card.add(open);
            card.add(Box.createVerticalStrut(8));
        }
        // assignment: open at once on an empty service, behind "+ Affecter un responsable" otherwise
        JPanel picker = picker(s, mine);
        if (!empty) {
            picker.setVisible(false);
            JButton add = Buttons.secondary(I18n.t("+ Affecter un responsable"));
            add.setAlignmentX(Component.LEFT_ALIGNMENT);
            add.setPreferredSize(new Dimension(add.getPreferredSize().width + 8, 38));
            add.setMaximumSize(add.getPreferredSize());
            add.addActionListener(e -> {
                add.setVisible(false);
                picker.setVisible(true);
                card.revalidate();
            });
            picker.putClientProperty("opener", add);
            card.add(add);
        }
        card.add(picker);
        return card;
    }

    /** A small figure box: the number, and what it counts. */
    private static JComponent mini(String value, String what, Color color) {
        RoundedPanel b = new RoundedPanel(12, Theme.isDark() ? Theme.SOFT : Theme.CREAM, null);
        b.setLayout(new RtlBoxLayout(b, BoxLayout.Y_AXIS));
        b.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        b.add(label(value, Theme.font(Font.BOLD, 18), color));
        b.add(label(what, Theme.font(Font.PLAIN, 11), Theme.MUTED));
        b.getAccessibleContext().setAccessibleName(value + " " + what);
        return b;
    }

    /** Photo, name and e-mail of one manager. */
    private static JComponent person(ManagerRow m) {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(new AvatarView(m.id(), m.fullName(), 40), BorderLayout.LINE_START);
        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new RtlBoxLayout(text, BoxLayout.Y_AXIS));
        text.add(Box.createVerticalGlue());
        text.add(label(m.fullName(), Theme.font(Font.BOLD, 14), Theme.DARK));
        text.add(label(m.email(), Theme.font(Font.PLAIN, 12), Theme.MUTED));
        text.add(Box.createVerticalGlue());
        row.add(text, BorderLayout.CENTER);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    /** The list of managers that can be given this service, and "Affecter". */
    private JPanel picker(Service s, List<ManagerRow> mine) {
        List<ManagerRow> candidates = candidatesFor(s);
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (candidates.isEmpty()) {
            p.add(label(I18n.t("Aucun autre responsable actif : créez d'abord un compte responsable."), Theme.font(Font.PLAIN, 12), Theme.MUTED));
            return p;
        }
        JComboBox<String> box = new JComboBox<>();
        box.addItem(I18n.t("Choisir un responsable"));
        for (ManagerRow m : candidates) {
            box.addItem(m.serviceName() == null ? m.fullName() + I18n.t(" · sans service") : m.fullName() + " · " + m.serviceName());
        }
        box.getAccessibleContext().setAccessibleName(I18n.f("Responsable à affecter au service {0}", s.name()));
        box.setPreferredSize(new Dimension(100, 38));
        JButton assign = Buttons.primary(I18n.t("Affecter"));
        assign.setPreferredSize(new Dimension(assign.getPreferredSize().width + 8, 38));
        // the list on its own line (full width), the buttons under it on the end side
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        box.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        p.add(box);
        p.add(Box.createVerticalStrut(8));
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel end = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
        end.setOpaque(false);
        end.add(assign);
        if (!mine.isEmpty() || !s.active()) {
            JButton cancel = Buttons.secondary(I18n.t("Annuler"));
            cancel.setPreferredSize(new Dimension(cancel.getPreferredSize().width, 38));
            cancel.addActionListener(e -> {
                p.setVisible(false);
                Object opener = p.getClientProperty("opener");
                if (opener instanceof JComponent c) c.setVisible(true);
                p.getParent().revalidate();
            });
            end.add(cancel);
        }
        row.add(end, BorderLayout.LINE_END);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        p.add(row);
        assign.addActionListener(e -> {
            int i = box.getSelectedIndex() - 1;
            if (i < 0) {
                setMessage(I18n.f("Choisissez le responsable à affecter au service « {0} ».", I18n.data(s.name())), true);
                return;
            }
            assign(candidates.get(i), s, assign);
        });
        return p;
    }

    /** Active managers without a service, as small cards with their photo. */
    private void fillWaiting() {
        waiting.removeAll();
        int n = 0;
        for (ManagerRow m : managers) {
            if (!m.active() || m.serviceId() != null) continue;
            RoundedPanel chip = new RoundedPanel(24, Theme.SURFACE, Theme.BORDER);
            chip.setLayout(new BorderLayout(10, 0));
            chip.setBorder(BorderFactory.createEmptyBorder(6, 8, 6, 16));
            chip.add(new AvatarView(m.id(), m.fullName(), 32), BorderLayout.LINE_START);
            JPanel t = new JPanel();
            t.setOpaque(false);
            t.setLayout(new RtlBoxLayout(t, BoxLayout.Y_AXIS));
            t.add(label(m.fullName(), Theme.font(Font.BOLD, 13), Theme.DARK));
            t.add(label(m.email(), Theme.font(Font.PLAIN, 11), Theme.MUTED));
            chip.add(t, BorderLayout.CENTER);
            waiting.add(chip);
            n++;
        }
        if (n == 0) waiting.add(label(I18n.t("Tous les responsables actifs ont un service."), Theme.font(Font.PLAIN, 13), Theme.SUCCESS));
        waiting.revalidate();
        waiting.repaint();
    }

    // =====================================================================
    // Data
    // =====================================================================
    private void reload() {
        new SwingWorker<Loaded, Void>() {
            @Override protected Loaded doInBackground() throws Exception {
                if (department == null) return new Loaded(adminDao.allServices(), adminDao.managers(), java.util.Map.of(), null, 0);
                List<Service> mine = new dao.DepartmentDao().services(department);
                java.util.Set<Integer> ids = new java.util.HashSet<>();
                for (Service s : mine) ids.add(s.id());
                List<ManagerRow> people = new ArrayList<>();
                for (ManagerRow m : adminDao.managers()) {
                    if (m.serviceId() == null || ids.contains(m.serviceId())) people.add(m);   // never another department's
                }
                // each service's figures: today, to confirm, new written requests, this week, the next one
                java.util.Map<Integer, Figures> figs = new java.util.HashMap<>();
                java.time.LocalDate d0 = java.time.LocalDate.now();
                java.time.LocalDateTime now = java.time.LocalDateTime.now();
                dao.AppointmentDao apptDao = new dao.AppointmentDao();
                dao.RequestDao requestDao = new dao.RequestDao();
                for (Service s : mine) {
                    int today = 0, confirm = 0, week = 0;
                    model.Appointment next = null;
                    for (model.Appointment a : apptDao.findByService(s.id())) {
                        model.AppointmentStatus st = a.status();
                        boolean live = st != model.AppointmentStatus.CANCELLED;
                        if (live && a.date().equals(d0)) today++;
                        if (st == model.AppointmentStatus.PENDING && !a.date().isBefore(d0)) confirm++;
                        if (live && !a.date().isBefore(d0) && a.date().isBefore(d0.plusDays(7))) week++;
                        boolean open = st == model.AppointmentStatus.PENDING || st == model.AppointmentStatus.CONFIRMED;
                        if (open && a.date().atTime(a.startTime()).isAfter(now)
                                && (next == null || a.date().atTime(a.startTime()).isBefore(next.date().atTime(next.startTime())))) next = a;
                    }
                    int requests = 0;
                    for (model.Request r : requestDao.findByService(s.id())) if (r.status() == model.RequestStatus.NEW) requests++;
                    figs.put(s.id(), new Figures(today, confirm, requests, week, next));
                }
                model.Department dep = new dao.DepartmentDao().find(department);
                int students = 0;
                for (dao.DepartmentDao.Summary sum : new dao.DepartmentDao().summaries()) {
                    if (sum.department().id() == department) students = sum.students();
                }
                return new Loaded(mine, people, figs, dep == null ? "" : dep.name(), students);
            }
            @Override protected void done() {
                try {
                    Loaded l = get();
                    services = l.services();
                    managers = l.managers();
                    figures = l.figures();
                    if (department != null) {
                        heroTitle.setText(I18n.data(l.departmentName()));
                        long people = managers.stream().filter(m -> m.active() && m.serviceId() != null).count();
                        heroSub.setText(I18n.f("{0} services · {1} responsables · {2} étudiants", services.size(), people, l.students()));
                    }
                    fillStats();
                    fillBoard();
                    fillWaiting();
                    List<Integer> ids = new ArrayList<>();
                    for (ManagerRow m : managers) ids.add(m.id());
                    Avatars.load(ids, () -> repaint());               // photos arrive after the names
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("Impossible de charger les responsables."), true);
                }
            }
        }.execute();
    }

    private void assign(ManagerRow chosen, Service target, JButton button) {
        boolean leavesEmpty = leavesServiceEmpty(chosen);
        if (leavesEmpty && JOptionPane.showConfirmDialog(this,
                I18n.f("{0} est le seul responsable du service « {1} ».\nCe service n'aura plus de responsable. Continuer ?",
                        chosen.fullName(), chosen.serviceName()),
                I18n.t("Confirmation"), JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
            return;
        }
        button.setEnabled(false);
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws Exception {
                int n = adminDao.assignManager(chosen.id(), target.id());
                if (n == 0) return I18n.t("Ce compte n'est plus un responsable actif.");
                String action = I18n.t("Responsable affecté : ") + chosen.fullName() + " → " + target.name()
                        + (chosen.serviceName() == null ? "" : I18n.t(" (ancien service : ") + chosen.serviceName() + ")");
                try {
                    auditDao.log(admin.id(), action);
                } catch (SQLException ignored) {
                    // the audit table is optional; the assignment was saved anyway
                }
                return null;
            }
            @Override protected void done() {
                button.setEnabled(true);
                try {
                    String error = get();
                    if (error != null) {
                        setMessage(error, true);
                    } else {
                        String text = chosen.fullName() + I18n.t(" est maintenant responsable du service « ") + target.name() + " ».";
                        if (leavesEmpty) text += I18n.t(" Le service « ") + chosen.serviceName() + I18n.t(" » n'a plus de responsable.");
                        setMessage(text, false);
                    }
                    reload();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("L'enregistrement a échoué."), true);
                }
            }
        }.execute();
    }

    /** True if the manager is the only active manager of his current service. */
    private boolean leavesServiceEmpty(ManagerRow chosen) {
        if (chosen.serviceId() == null) return false;
        for (ManagerRow m : managers) {
            if (m.id() != chosen.id() && m.active() && m.serviceId() != null
                    && m.serviceId().equals(chosen.serviceId())) return false;
        }
        return true;
    }

    // =====================================================================
    // Helpers
    // =====================================================================
    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private void setMessage(String text, boolean error) {
        message.setText(text);
        message.setForeground(error ? Theme.ERROR : Theme.SUCCESS);
    }
}
