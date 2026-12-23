package ui.student;

import ui.common.RatingDialog;

import ui.common.RtlBoxLayout;
import ui.common.I18n;

import model.User;
import ui.auth.LoginFrame;
import ui.assistant.AssistantScreen;
import ui.common.AppShell;
import ui.common.WelcomeOverlay;
import ui.common.NotificationCenter;
import ui.common.NotificationsScreen;
import ui.common.PageHeader;
import ui.common.SidebarMenu;
import ui.common.ScrollPage;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComponent;
import javax.swing.JPanel;
import java.util.List;
import java.util.function.Consumer;

public final class StudentApp {
    private StudentApp() {}

    public static void open(User user) {
        open(user, null);
    }

    /** @param startKey the page to open; null right after login (then the welcome animation plays) */
    public static void open(User user, String startKey) {
        String first = startKey != null ? startKey : "book";
        String[] current = {first};                     // the page shown, reopened after a language change
        AssistantScreen[] assistant = new AssistantScreen[1];   // one chat per window, kept between visits
        List<SidebarMenu.Entry> entries = List.of(
            new SidebarMenu.Entry("book", I18n.t("Prendre rendez-vous")),
            new SidebarMenu.Entry("mine", I18n.t("Mes rendez-vous")),
            new SidebarMenu.Entry("notifications", I18n.t("Notifications")),
            new SidebarMenu.Entry("account", I18n.t("Mon compte")),
            new SidebarMenu.Entry("help", I18n.t("Aide")),
            new SidebarMenu.Entry("support", I18n.t("Support")),
            new SidebarMenu.Entry("assistant", I18n.t("Maw3idi")));

        AppShell[] shell = new AppShell[1];
        SidebarMenu[] menuRef = new SidebarMenu[1];
        Consumer<String> navigate = key -> menuRef[0].select(key);
        NotificationCenter notifications = new NotificationCenter(user, navigate);
        Runnable logout = () -> {                       // "Se déconnecter", also used after inactivity
            notifications.stop();
            BookingScreen.forget(user.id());         // a booking in progress stays only while signed in
            I18n.setPersister(null);                 // nobody signed in any more
            I18n.setReloader(null);
            shell[0].dispose();
            new LoginFrame().setVisible(true);
        };
        SidebarMenu menu = new SidebarMenu(I18n.t("Espace étudiant"), entries, first,
                key -> { current[0] = key; shell[0].showScreen("assistant".equals(key) ? AssistantScreen.of(assistant, user, I18n.t("Espace étudiant")) : screenFor(key, entries, user, notifications, navigate)); },
                logout);
        menuRef[0] = menu;
        notifications.addListener(n -> menu.setBadge("notifications", n));
        shell[0] = new AppShell(user, I18n.t("Espace étudiant"), menu, notifications);
        shell[0].setPageResponse(0.20);   // pages change tens of times a day: quick, under 300 ms (Emil Kowalski)
        shell[0].enableIdleLogout(logout);                // administrator's "Sessions" setting
        shell[0].enableAssistantButton(() -> menu.select("assistant"),          // round button on every page: small chat window
                () -> AssistantScreen.popupChat(assistant, user, I18n.t("Espace étudiant")));
        shell[0].showScreen("assistant".equals(first) ? AssistantScreen.of(assistant, user, I18n.t("Espace étudiant")) : screenFor(first, entries, user, notifications, navigate));
        shell[0].setVisible(true);
        if (startKey == null) WelcomeOverlay.play(shell[0], user);   // "Bienvenue" animation after login
        shell[0].enableGuide(user, navigate, startKey == null);   // step-by-step guide: first login, F1, footer
        if (startKey == null) RatingDialog.offerAfterLogin(shell[0], user,    // a finished appointment waits for a rating
                () -> { if ("mine".equals(current[0])) menu.select("mine"); });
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
                                        NotificationCenter notifications, Consumer<String> navigate) {
                if (key.equals("notifications")) return new ScrollPage(new NotificationsScreen(notifications, I18n.t("Espace étudiant")));
                if (key.equals("book")) return new ScrollPage(new BookingScreen(user));
                if (key.equals("mine")) return new ScrollPage(new MyAppointmentsScreen(user, day -> {   // a free day of the calendar: book on it
                    BookingScreen.startOn(user.id(), day);
                    navigate.accept("book");
                }));
                if (key.equals("account")) return new ScrollPage(new MyAccountScreen(user));
                if (key.equals("help")) return new ScrollPage(new HelpScreen(user));
                if (key.equals("support")) return new ScrollPage(new MySupportScreen(user));

        String label = entries.stream().filter(e -> e.key().equals(key)).findFirst().get().label();
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(BorderFactory.createEmptyBorder(32, 40, 32, 40));
        p.add(new PageHeader(I18n.t("Espace étudiant / ") + label, label, I18n.t("Cet écran sera construit prochainement.")));
        p.add(Box.createVerticalGlue());
        return p;
    }
}