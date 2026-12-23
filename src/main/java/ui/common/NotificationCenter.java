package ui.common;

import dao.NotificationDao;
import model.Notification;
import model.User;

import javax.swing.SwingWorker;
import javax.swing.Timer;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The notification state of one open window: the unread count, kept fresh every 20 seconds, and the
 * actions shared by the bell and the Notifications page (open one, mark all read).
 * Every database call runs in a SwingWorker; listeners are called on the interface thread.
 */
public class NotificationCenter {
    private static final int REFRESH_MS = 20_000;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static DateTimeFormatter DAY_TIME() { return I18n.date("dd/MM 'à' HH:mm"); }

    private final NotificationDao dao = new NotificationDao();
    private final User user;
    private final Consumer<String> navigate;
    private final List<Consumer<Integer>> listeners = new ArrayList<>();
    private final Timer timer = new Timer(REFRESH_MS, e -> refresh());
    private int unread;

    /** @param navigate opens a menu entry by its key (the notification's target) */
    public NotificationCenter(User user, Consumer<String> navigate) {
        this.user = user;
        this.navigate = navigate;
    }

    public User user() { return user; }
    public int unread() { return unread; }

    /** Starts the periodic refresh (and refreshes at once). */
    public void start() {
        refresh();
        timer.start();
    }

    /** Stops the refresh, e.g. on logout, so a closed window stops asking the database. */
    public void stop() { timer.stop(); }

    /** Called with the new unread count after every refresh (on the interface thread). */
    public void addListener(Consumer<Integer> l) {
        listeners.add(l);
        l.accept(unread);
    }

    public void removeListener(Consumer<Integer> l) { listeners.remove(l); }

    public void refresh() {
        new SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() throws Exception {
                if (user.role() == model.Role.STUDENT) dao.sendDueReminders(user.id());   // "Rappel : … demain"
                return dao.unreadCount(user.id());
            }
            @Override protected void done() {
                try {
                    unread = get();
                } catch (Exception ex) {
                    System.err.println("Notifications unavailable: " + ex.getMessage());
                    return;
                }
                for (Consumer<Integer> l : new ArrayList<>(listeners)) l.accept(unread);
            }
        }.execute();
    }

    /** Loads the newest notifications in the background, then hands them over on the interface thread. */
    public void load(boolean unreadOnly, int limit, Consumer<List<Notification>> onLoaded, Runnable onError) {
        new SwingWorker<List<Notification>, Void>() {
            @Override protected List<Notification> doInBackground() throws Exception {
                return dao.list(user.id(), unreadOnly, limit);
            }
            @Override protected void done() {
                try {
                    onLoaded.accept(get());
                } catch (Exception ex) {
                    ex.printStackTrace();
                    if (onError != null) onError.run();
                }
            }
        }.execute();
    }

    /** Marks it read, then opens the screen it is about. */
    public void open(Notification n) {
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                if (!n.read()) dao.markRead(n.id(), user.id());
                return null;
            }
            @Override protected void done() {
                refresh();
                if (n.target() != null && n.target().startsWith("receipt:")) {           // the appointment's PDF receipt
                    try {
                        Receipt.open(Integer.parseInt(n.target().substring(8)), user, null);
                    } catch (NumberFormatException ignored) {
                        navigate.accept("mine");
                    }
                } else if (n.target() != null && n.target().startsWith("rate:")) {      // "Donner mon avis"
                    try {
                        RatingDialog.open(null, user, Integer.parseInt(n.target().substring(5)), null);
                    } catch (NumberFormatException ignored) {
                        navigate.accept("mine");
                    }
                } else if (n.target() != null) navigate.accept(n.target());
            }
        }.execute();
    }

    public void markAllRead(Runnable after) {
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                dao.markAllRead(user.id());
                return null;
            }
            @Override protected void done() {
                refresh();
                if (after != null) after.run();
            }
        }.execute();
    }

    public void showAll() { navigate.accept("notifications"); }

    /** Opens the user's own page: "Mon compte" for a student, "Paramètres" for a manager or an admin. */
    public void openProfile() { navigate.accept(profileKey()); }

    public String profileKey() { return user.role() == model.Role.STUDENT ? "account" : "settings"; }

    /** "à l'instant", "il y a 5 min", "il y a 2 h", "hier à 14:05", "12/11 à 09:00". */
    public static String when(LocalDateTime t) {
        LocalDateTime now = LocalDateTime.now();
        long minutes = Duration.between(t, now).toMinutes();
        if (minutes < 1) return I18n.t("à l'instant");
        if (minutes < 60) return I18n.f("il y a {0} min", minutes);
        if (t.toLocalDate().equals(LocalDate.now())) return I18n.f("il y a {0} h", minutes / 60);
        if (t.toLocalDate().equals(LocalDate.now().minusDays(1))) return I18n.f("hier à {0}", t.format(TIME));
        return t.format(DAY_TIME());
    }
}
