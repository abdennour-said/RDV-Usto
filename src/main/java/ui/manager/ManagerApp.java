package ui.manager;

import ui.common.RtlBoxLayout;
import ui.common.I18n;
import model.Appointment;
import model.Request;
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
import java.util.function.Consumer;

public final class ManagerApp {
    private ManagerApp() {}

    public static void open(User user) {
        open(user, null);
    }

    /** @param startKey the page to open; null right after login (then the welcome animation plays) */
    public static void open(User user, String startKey) {
        Crumbs.setServiceName(null);                    // "Mon service / …"
        String first = startKey != null ? startKey : "dashboard";
        String[] current = {first};                     // the page shown, reopened after a language change
        AssistantScreen[] assistant = new AssistantScreen[1];   // one chat per window, kept between visits
        List<SidebarMenu.Entry> entries = List.of(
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
        // detail pages: shown inside the same shell, the matching menu entry stays highlighted
        Consumer<Appointment> openAppointment = a -> shell[0].showScreen(new ScrollPage(
                new AppointmentDetailScreen(a, () -> menuRef[0].select("appointments"))));
        Consumer<Request> openRequest = r -> shell[0].showScreen(new ScrollPage(
                new RequestTreatmentScreen(r, user.serviceId(), () -> menuRef[0].select("requests"))));
        Runnable logout = () -> {                       // "Se déconnecter", also used after inactivity
            notifications.stop();
            I18n.setPersister(null);                 // nobody signed in any more
            I18n.setReloader(null);
            shell[0].dispose();
            new LoginFrame().setVisible(true);
        };
        SidebarMenu menu = new SidebarMenu(I18n.t("Responsable de service"), entries, first,
                key -> { current[0] = key; shell[0].showScreen("assistant".equals(key) ? AssistantScreen.of(assistant, user, I18n.t("Mon service")) : screenFor(key, entries, user, navigate, openAppointment, openRequest, notifications)); },
                logout);
        menuRef[0] = menu;
        notifications.addListener(n -> menu.setBadge("notifications", n));
        shell[0] = new AppShell(user, I18n.t("Responsable de service"), menu, notifications);
        shell[0].enableIdleLogout(logout);                // administrator's "Sessions" setting
        shell[0].enableAssistantButton(() -> menu.select("assistant"),          // round button on every page: small chat window
                () -> AssistantScreen.popupChat(assistant, user, I18n.t("Mon service")));
        shell[0].showScreen("assistant".equals(first) ? AssistantScreen.of(assistant, user, I18n.t("Mon service")) : screenFor(first, entries, user, navigate, openAppointment, openRequest, notifications));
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
                                        Consumer<String> navigate, Consumer<Appointment> openAppointment,
                                        Consumer<Request> openRequest, NotificationCenter notifications) {
        if (key.equals("announcements")) return new ScrollPage(new AnnouncementsScreen(user, I18n.t("Mon service")));
        if (key.equals("notifications")) return new ScrollPage(new NotificationsScreen(notifications, I18n.t("Mon service")));
        if (key.equals("dashboard")) return new ScrollPage(new DashboardScreen(user.serviceId(), navigate, openAppointment));
        if (key.equals("appointments")) return new ScrollPage(new AppointmentsScreen(user.serviceId(), openAppointment));
        if (key.equals("availabilities")) return new ScrollPage(new AvailabilitiesScreen(user.serviceId()));
        if (key.equals("requests")) return new ScrollPage(new RequestsScreen(user.serviceId(), openRequest));
        if (key.equals("stats")) return new ScrollPage(new StatsScreen(user.serviceId()));
        if (key.equals("faq")) return new ScrollPage(new FaqScreen(user));
        if (key.equals("settings")) return new ScrollPage(new SettingsScreen(user));

        String label = entries.stream().filter(e -> e.key().equals(key)).findFirst().get().label();
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(BorderFactory.createEmptyBorder(32, 40, 32, 40));
        p.add(new PageHeader(I18n.t("Mon service / ") + label, label, I18n.t("Cet écran sera construit prochainement.")));
        p.add(Box.createVerticalGlue());
        return p;
    }
}