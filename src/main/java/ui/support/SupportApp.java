package ui.support;

import dao.SupportDao;
import model.Ticket;
import model.User;
import ui.assistant.AssistantScreen;
import ui.auth.LoginFrame;
import ui.common.AppShell;
import ui.common.I18n;
import ui.common.NotificationCenter;
import ui.common.NotificationsScreen;
import ui.common.ScrollPage;
import ui.common.SidebarMenu;
import ui.common.WelcomeOverlay;
import ui.manager.SettingsScreen;

import javax.swing.JComponent;
import javax.swing.SwingWorker;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * Window of a support member (help desk): "Demandes d'aide" (the students' requests, with a badge for
 * those waiting for support), "Dossiers étudiants" (find a student, see their account and appointments,
 * a few account actions), notifications, the assistant and the member's own settings.
 */
public final class SupportApp {
    private SupportApp() {}

    public static void open(User user) { open(user, null); }

    /** @param startKey the page to open; null right after login (then the welcome animation plays) */
    public static void open(User user, String startKey) {
        String root = I18n.t("Support");
        String first = startKey != null ? startKey : "tickets";
        String[] current = {first};
        AssistantScreen[] assistant = new AssistantScreen[1];
        List<SidebarMenu.Entry> entries = List.of(
                new SidebarMenu.Entry("tickets", I18n.t("Demandes d'aide")),
                new SidebarMenu.Entry("students", I18n.t("Dossiers étudiants")),
                new SidebarMenu.Entry("notifications", I18n.t("Notifications")),
                new SidebarMenu.Entry("assistant", I18n.t("Maw3idi")),
                new SidebarMenu.Entry("settings", I18n.t("Paramètres")));

        AppShell[] shell = new AppShell[1];
        SidebarMenu[] menuRef = new SidebarMenu[1];
        Consumer<String> navigate = key -> menuRef[0].select(key);
        NotificationCenter notifications = new NotificationCenter(user, navigate);

        // detail pages: shown inside the same window, the matching menu entry stays highlighted
        @SuppressWarnings("unchecked") Consumer<Ticket>[] openTicket = new Consumer[1];
        IntConsumer openStudent = id -> shell[0].showScreen(new ScrollPage(
                new StudentFileScreen(user, id, () -> menuRef[0].select("students"), openTicket[0])));
        openTicket[0] = t -> shell[0].showScreen(new ScrollPage(
                new TicketScreen(user, t, () -> menuRef[0].select("tickets"), openStudent)));

        Runnable logout = () -> {
            notifications.stop();
            I18n.setPersister(null);
            I18n.setReloader(null);
            shell[0].dispose();
            new LoginFrame().setVisible(true);
        };
        Consumer<String> show = key -> {
            current[0] = key;
            shell[0].showScreen(switch (key) {
                case "assistant" -> AssistantScreen.of(assistant, user, root);
                case "students" -> new ScrollPage(new StudentSearchScreen(openStudent));
                case "notifications" -> new ScrollPage(new NotificationsScreen(notifications, root));
                case "settings" -> new ScrollPage(new SettingsScreen(user));
                default -> tickets(user, openTicket[0]);
            });
        };
        SidebarMenu menu = new SidebarMenu(root, entries, first, show, logout);
        menuRef[0] = menu;
        notifications.addListener(n -> {
            menu.setBadge("notifications", n);
            waitingBadge(menu);                            // "Demandes d'aide": how many wait for support
        });
        shell[0] = new AppShell(user, root, menu, notifications);
        shell[0].enableIdleLogout(logout);
        shell[0].enableAssistantButton(() -> menu.select("assistant"), () -> AssistantScreen.popupChat(assistant, user, root));
        show.accept(first);
        shell[0].setVisible(true);
        if (startKey == null) WelcomeOverlay.play(shell[0], user);
        shell[0].enableGuide(user, navigate, startKey == null);
        notifications.start();
        waitingBadge(menu);
        I18n.setReloader(() -> {
            notifications.stop();
            AppShell.keepBoundsOf(shell[0]);
            shell[0].dispose();
            open(user, current[0]);
        });
    }

    private static JComponent tickets(User user, Consumer<Ticket> openTicket) {
        return new ScrollPage(new TicketsScreen(user, openTicket));
    }

    private static void waitingBadge(SidebarMenu menu) {
        new SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() throws Exception { return new SupportDao().waitingForSupport(); }
            @Override protected void done() {
                try {
                    menu.setBadge("tickets", get());
                } catch (Exception ex) {
                    System.err.println("Support badge not loaded: " + ex.getMessage());
                }
            }
        }.execute();
    }
}
