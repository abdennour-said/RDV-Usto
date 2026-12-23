package ui.admin;

import ui.common.RtlBoxLayout;
import ui.common.I18n;
import model.User;
import ui.auth.LoginFrame;
import ui.common.AnnouncementsScreen;
import ui.assistant.AssistantScreen;
import ui.common.AppShell;
import ui.common.WelcomeOverlay;
import ui.common.NotificationCenter;
import ui.common.NotificationsScreen;
import ui.common.PageHeader;
import ui.common.ScrollPage;
import ui.common.SidebarMenu;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JPanel;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import model.Service;

/** Window of the super administrator: menu on the left, one screen in the middle. */
public final class AdminApp {
    private AdminApp() {}

    public static void open(User user) {
        open(user, null);
    }

    /** @param startKey the page to open; null right after login (then the welcome animation plays) */
    public static void open(User user, String startKey) {
        String first = startKey != null ? startKey : "dashboard";
        String[] current = {first};                     // the page shown, reopened after a language change
        AssistantScreen[] assistant = new AssistantScreen[1];   // one chat per window, kept between visits
        List<SidebarMenu.Entry> entries = List.of(
            new SidebarMenu.Entry("dashboard", I18n.t("Vue d'ensemble")),
            new SidebarMenu.Entry("departments", I18n.t("Départements")),
            new SidebarMenu.Entry("services", I18n.t("Services")),
            new SidebarMenu.Entry("managers", I18n.t("Responsables")),
            new SidebarMenu.Entry("users", I18n.t("Utilisateurs")),
            new SidebarMenu.Entry("appointments", I18n.t("Rendez-vous")),
            new SidebarMenu.Entry("reports", I18n.t("Rapports")),
            new SidebarMenu.Entry("announcements", I18n.t("Annonces")),
            new SidebarMenu.Entry("assistant", I18n.t("Maw3idi")),
            new SidebarMenu.Entry("notifications", I18n.t("Notifications")),
            new SidebarMenu.Entry("settings", I18n.t("Paramètres")),
            new SidebarMenu.Entry("audit", I18n.t("Journal d'audit")));

        AppShell[] shell = new AppShell[1];
        SidebarMenu[] menuRef = new SidebarMenu[1];
        Consumer<String> navigate = key -> menuRef[0].select(key);
        NotificationCenter notifications = new NotificationCenter(user, navigate);
        // "Nouveau service" / "Gérer": the editor page inside the same window; back to the list afterwards
        AtomicReference<Consumer<Service>> openEditor = new AtomicReference<>();
        openEditor.set(s -> shell[0].showScreen(new ScrollPage(new ServiceEditorScreen(user, s,
                () -> menuRef[0].select("services"),
                flash -> shell[0].showScreen(new ScrollPage(new ServicesScreen(user, openEditor.get(), flash)))))));
        Runnable logout = () -> {                       // "Se déconnecter", also used after inactivity
            notifications.stop();
            I18n.setPersister(null);                 // nobody signed in any more
            I18n.setReloader(null);
            shell[0].dispose();
            new LoginFrame().setVisible(true);
        };
        SidebarMenu menu = new SidebarMenu(I18n.t("Super administrateur"), entries, first,
                key -> { current[0] = key; shell[0].showScreen("assistant".equals(key) ? AssistantScreen.of(assistant, user, I18n.t("Administration")) : screenFor(key, entries, user, navigate, notifications, openEditor.get())); },
                logout);
        menuRef[0] = menu;
        notifications.addListener(n -> menu.setBadge("notifications", n));
        shell[0] = new AppShell(user, I18n.t("Super administrateur"), menu, notifications);
        shell[0].enableIdleLogout(logout);                // administrator's "Sessions" setting
        shell[0].enableAssistantButton(() -> menu.select("assistant"),          // round button on every page: small chat window
                () -> AssistantScreen.popupChat(assistant, user, I18n.t("Administration")));
        shell[0].showScreen("assistant".equals(first) ? AssistantScreen.of(assistant, user, I18n.t("Administration")) : screenFor(first, entries, user, navigate, notifications, openEditor.get()));
        shell[0].setVisible(true);
        if (startKey == null) WelcomeOverlay.play(shell[0], user);   // "Bienvenue" animation after login
        shell[0].enableGuide(user, navigate, startKey == null);   // step-by-step guide: first login, F1, footer
        notifications.start();
        // a new language: rebuild this window, on the same page and at the same place
        I18n.setReloader(() -> {
            notifications.stop();
            AppShell.keepBoundsOf(shell[0]);
            shell[0].dispose();
            open(user, current[0]);
        });
    }

    private static JComponent screenFor(String key, List<SidebarMenu.Entry> entries, User user,
                                        Consumer<String> navigate, NotificationCenter notifications,
                                        Consumer<Service> openEditor) {
        if (key.equals("announcements")) return new ScrollPage(new AnnouncementsScreen(user, I18n.t("Administration")));
        if (key.equals("notifications")) return new ScrollPage(new NotificationsScreen(notifications, I18n.t("Administration")));
        if (key.equals("dashboard")) return new ScrollPage(new AdminDashboardScreen(navigate, openEditor));
        if (key.equals("managers")) return new ScrollPage(new ManagersScreen(user, navigate));
        if (key.equals("users")) return new ScrollPage(new UsersScreen(user));
        if (key.equals("departments")) return new ScrollPage(new DepartmentsScreen(user));
        if (key.equals("appointments")) return new ScrollPage(new AdminAppointmentsScreen());
        if (key.equals("reports")) return new ScrollPage(new ReportsScreen());
        if (key.equals("services")) return new ScrollPage(new ServicesScreen(user, openEditor, null));
        if (key.equals("settings")) return new ScrollPage(new AdminSettingsScreen(user));
        if (key.equals("audit")) return new ScrollPage(new AuditScreen());

        String label = entries.stream().filter(e -> e.key().equals(key)).findFirst().get().label();
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(BorderFactory.createEmptyBorder(32, 40, 32, 40));
        p.add(new PageHeader(I18n.t("Administration / ") + label, label, I18n.t("Cet écran sera construit à l'étape suivante.")));
        p.add(Box.createVerticalGlue());
        return p;
    }
}