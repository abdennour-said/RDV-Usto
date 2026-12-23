package ui.department;

import dao.DepartmentDao;
import model.Appointment;
import model.Department;
import model.Request;
import model.Role;
import model.Service;
import model.User;
import ui.admin.ManagersScreen;
import ui.assistant.AssistantScreen;
import ui.auth.LoginFrame;
import ui.common.AnnouncementsScreen;
import ui.common.AppShell;
import ui.common.I18n;
import ui.common.NotificationCenter;
import ui.common.NotificationsScreen;
import ui.common.PageHeader;
import ui.common.RtlBoxLayout;
import ui.common.ScrollPage;
import ui.common.ServiceIcon;
import ui.common.SidebarMenu;
import ui.common.Theme;
import ui.common.WelcomeOverlay;
import ui.manager.AppointmentDetailScreen;
import ui.manager.AppointmentsScreen;
import ui.manager.AvailabilitiesScreen;
import ui.manager.Crumbs;
import ui.manager.DashboardScreen;
import ui.manager.FaqScreen;
import ui.manager.RequestTreatmentScreen;
import ui.manager.RequestsScreen;
import ui.manager.SettingsScreen;
import ui.manager.StatsScreen;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.util.List;
import java.util.function.Consumer;
import java.util.prefs.Preferences;

/**
 * Window of a department manager ("Responsable de département"): every service of their academic
 * department. "Mon département" shows all the services together (with their managers, who can be
 * assigned there); the other pages are the service manager's pages, for the service chosen in the bar
 * at the top ("Service : …"). Changing the service rebuilds the window on the same page, so every page
 * and the assistant work on that service, with the same checks as for a service manager (the chosen
 * service is always one of the department's).
 */
public final class DepartmentApp {
    private DepartmentApp() {}

    private static final Preferences PREFS = Preferences.userNodeForPackage(DepartmentApp.class);

    public static void open(User user) { open(user, null); }

    /** Loads the department and its services, then opens the window ({@code startKey} null after login). */
    public static void open(User user, String startKey) {
        new SwingWorker<Object[], Void>() {
            @Override protected Object[] doInBackground() throws Exception {
                DepartmentDao dao = new DepartmentDao();
                Integer id = dao.departmentOfUser(user.id());
                Department d = id == null ? null : dao.find(id);
                List<Service> services = d == null ? List.of()
                        : dao.services(d.id()).stream().filter(Service::active).toList();
                return new Object[]{d, services};
            }
            @Override @SuppressWarnings("unchecked") protected void done() {
                try {
                    Object[] r = get();
                    build(user, (Department) r[0], (List<Service>) r[1], startKey);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    JOptionPane.showMessageDialog(null, I18n.t("Impossible de charger votre département."),
                            I18n.t("Erreur"), JOptionPane.ERROR_MESSAGE);
                    new LoginFrame().setVisible(true);
                }
            }
        }.execute();
    }

    private static void build(User user, Department department, List<Service> services, String startKey) {
        String root = department == null ? I18n.t("Mon département") : department.name();
        String first = startKey != null ? startKey : "department";
        String[] current = {first};

        // the service the pages work on: the last one chosen on this computer, else the first
        int saved = PREFS.getInt("service_" + user.id(), -1);
        Service chosen = services.stream().filter(s -> s.id() == saved).findFirst()
                .orElse(services.isEmpty() ? null : services.get(0));
        // what the service pages receive: this account, with the chosen service as "its" service
        User view = new User(user.id(), user.fullName(), user.email(), Role.DEPT_MANAGER, chosen == null ? null : chosen.id());
        AssistantScreen[] assistant = new AssistantScreen[1];

        List<SidebarMenu.Entry> entries = List.of(
                new SidebarMenu.Entry("department", I18n.t("Mon département")),
                new SidebarMenu.Entry("dashboard", I18n.t("Tableau de bord")),
                new SidebarMenu.Entry("appointments", I18n.t("Rendez-vous")),
                new SidebarMenu.Entry("availabilities", I18n.t("Disponibilités")),
                new SidebarMenu.Entry("requests", I18n.t("Demandes étudiants")),
                new SidebarMenu.Entry("faq", I18n.t("Questions fréquentes")),
                new SidebarMenu.Entry("announcements", I18n.t("Annonces")),
                new SidebarMenu.Entry("assistant", I18n.t("Maw3idi")),
                new SidebarMenu.Entry("stats", I18n.t("Statistiques")),
                new SidebarMenu.Entry("notifications", I18n.t("Notifications")),
                new SidebarMenu.Entry("settings", I18n.t("Paramètres")));

        AppShell[] shell = new AppShell[1];
        SidebarMenu[] menuRef = new SidebarMenu[1];
        Consumer<String> navigate = key -> menuRef[0].select(key);
        NotificationCenter notifications = new NotificationCenter(user, navigate);
        Runnable[] reopen = new Runnable[1];
        // another service: remembered, then the window is rebuilt on the same page (or on {@code page})
        java.util.function.BiConsumer<Service, String> switchToPage = (s, page) -> {
            PREFS.putInt("service_" + user.id(), s.id());
            if (page != null) current[0] = page;
            reopen[0].run();
        };
        Consumer<Service> switchTo = s -> switchToPage.accept(s, null);
        Consumer<Appointment> openAppointment = a -> shell[0].showScreen(withBar(new ScrollPage(
                new AppointmentDetailScreen(a, () -> menuRef[0].select("appointments"))), department, services, chosen, switchTo));
        Consumer<Request> openRequest = r -> shell[0].showScreen(withBar(new ScrollPage(
                new RequestTreatmentScreen(r, view.serviceId(), () -> menuRef[0].select("requests"))), department, services, chosen, switchTo));
        Runnable logout = () -> {
            notifications.stop();
            I18n.setPersister(null);
            I18n.setReloader(null);
            shell[0].dispose();
            new LoginFrame().setVisible(true);
        };
        Consumer<String> show = key -> {
            current[0] = key;
            if ("assistant".equals(key)) {
                shell[0].showScreen(AssistantScreen.of(assistant, view, root));
                return;
            }
            shell[0].showScreen(screenFor(key, user, view, department, services, chosen, navigate, switchTo, switchToPage,
                    openAppointment, openRequest, notifications, root));
        };
        SidebarMenu menu = new SidebarMenu(I18n.t("Responsable de département"), entries, first, show, logout);
        menuRef[0] = menu;
        notifications.addListener(n -> menu.setBadge("notifications", n));
        shell[0] = new AppShell(user, I18n.t("Responsable de département"), menu, notifications);
        shell[0].enableIdleLogout(logout);
        shell[0].enableAssistantButton(() -> menu.select("assistant"),
                () -> AssistantScreen.popupChat(assistant, view, root));
        show.accept(first);
        shell[0].setVisible(true);
        if (startKey == null) WelcomeOverlay.play(shell[0], user);
        shell[0].enableGuide(user, navigate, startKey == null);   // step-by-step guide: first login, F1, footer
        notifications.start();
        reopen[0] = () -> {
            notifications.stop();
            AppShell.keepBoundsOf(shell[0]);
            shell[0].dispose();
            open(user, current[0]);
        };
        I18n.setReloader(reopen[0]);                  // a new language: same rebuild
    }

    private static JComponent screenFor(String key, User user, User view, Department department, List<Service> services,
                                        Service chosen, Consumer<String> navigate, Consumer<Service> switchTo,
                                        java.util.function.BiConsumer<Service, String> switchToPage,
                                        Consumer<Appointment> openAppointment, Consumer<Request> openRequest,
                                        NotificationCenter notifications, String root) {
        Crumbs.setServiceName(chosen != null ? I18n.data(chosen.name()) : null);
        if (department == null) return message(root, I18n.t("Aucun département n'est associé à ce compte. Contactez l'administration."));
        // "Ouvrir ce service" on a card: that service's dashboard
        if (key.equals("department")) return new ScrollPage(new ManagersScreen(user, navigate, department.id(), s -> {
            if (chosen != null && s.id() == chosen.id()) navigate.accept("dashboard");
            else switchToPage.accept(s, "dashboard");
        }));
        if (key.equals("announcements")) return new ScrollPage(new AnnouncementsScreen(user, root, department.id()));
        if (key.equals("notifications")) return new ScrollPage(new NotificationsScreen(notifications, root));
        if (chosen == null) return message(root, I18n.t("Aucun service dans votre département pour le moment : l'administrateur doit y ajouter des services."));
        JComponent page = switch (key) {
            case "dashboard" -> new ScrollPage(new DashboardScreen(chosen.id(), navigate, openAppointment));
            case "appointments" -> new ScrollPage(new AppointmentsScreen(chosen.id(), openAppointment));
            case "availabilities" -> new ScrollPage(new AvailabilitiesScreen(chosen.id()));
            case "requests" -> new ScrollPage(new RequestsScreen(chosen.id(), openRequest));
            case "stats" -> new ScrollPage(new StatsScreen(chosen.id()));
            case "faq" -> new ScrollPage(new FaqScreen(view));
            case "settings" -> new ScrollPage(new SettingsScreen(view));
            default -> message(root, I18n.t("Cet écran sera construit prochainement."));
        };
        return withBar(page, department, services, chosen, switchTo);
    }

    /** The bar above a service page: "Service : [list]", and the department's name. */
    private static JComponent withBar(JComponent page, Department department, List<Service> services, Service chosen,
                                      Consumer<Service> switchTo) {
        JPanel bar = new JPanel(new BorderLayout(16, 0));
        bar.setBackground(Theme.SURFACE);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(10, 40, 10, 40)));
        JPanel start = new JPanel(new FlowLayout(FlowLayout.LEADING, 10, 0));
        start.setOpaque(false);
        JLabel title = new JLabel(I18n.t("Service :"));
        title.setFont(Theme.font(Font.BOLD, 13));
        title.setForeground(Theme.DARK);
        start.add(title);
        JComboBox<Service> box = new JComboBox<>(services.toArray(new Service[0]));
        box.setSelectedItem(chosen);
        box.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> l, Object v, int i, boolean sel, boolean foc) {
                super.getListCellRendererComponent(l, v, i, sel, foc);
                if (v instanceof Service s) {
                    setText(I18n.data(s.name()));
                    setIcon(ServiceIcon.of(s, 16, null));
                    setIconTextGap(8);
                }
                return this;
            }
        });
        box.setFont(Theme.font(Font.BOLD, 13));
        box.setPreferredSize(new Dimension(Math.max(240, box.getPreferredSize().width + 20), 36));
        box.getAccessibleContext().setAccessibleName(I18n.t("Service sur lequel vous travaillez"));
        box.addActionListener(e -> {
            Object s = box.getSelectedItem();
            if (s instanceof Service svc && svc.id() != chosen.id()) switchTo.accept(svc);
        });
        start.add(box);
        bar.add(start, BorderLayout.LINE_START);
        JLabel dept = new JLabel(I18n.f("{0} · {1} service(s)", I18n.data(department.name()), services.size()));
        dept.setFont(Theme.font(Font.PLAIN, 13));
        dept.setForeground(Theme.MUTED);
        bar.add(dept, BorderLayout.LINE_END);

        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.add(bar, BorderLayout.NORTH);
        p.add(page, BorderLayout.CENTER);
        return p;
    }

    private static JComponent message(String root, String text) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(BorderFactory.createEmptyBorder(32, 40, 32, 40));
        p.add(new PageHeader(root, I18n.t("Mon département"), text));
        p.add(Box.createVerticalGlue());
        return p;
    }
}
