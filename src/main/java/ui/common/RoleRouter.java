package ui.common;

import dao.UserDao;
import model.Role;
import model.User;
import ui.admin.AdminApp;
import ui.manager.ManagerApp;
import ui.student.StudentApp;

import javax.swing.SwingWorker;
import java.util.List;

public final class RoleRouter {
    private RoleRouter() {}

    /**
     * Opens the window of the user's role, in the user's own theme (Clair/Sombre + accent).
     * The theme and the photo are read in the background first; if that fails the window opens anyway.
     */
    public static void open(User u) {
        boolean pickedOnLoginScreen = I18n.takeChoiceMadeBeforeLogin();
        new SwingWorker<String[], Void>() {
            @Override protected String[] doInBackground() throws Exception {
                // the icons the administrator chose for the services, used by every screen
                try {
                    for (model.Service s : new dao.AdminDao().allServices()) ServiceIcon.remember(s);
                } catch (Exception ex) {
                    System.err.println("Service icons not loaded: " + ex.getMessage());
                }
                I18n.reloadDataTexts();                       // services' and departments' names in AR / EN
                String[] look = new UserDao().appearance(u.id());
                String language = null;
                try {
                    language = new UserDao().language(u.id());
                } catch (Exception ex) {
                    System.err.println("Language not loaded: " + ex.getMessage());
                }
                return new String[]{look[0], look[1], language};
            }
            @Override protected void done() {
                try {
                    String[] look = get();
                    Theme.apply(Theme.parseMode(look[0]), Theme.parseAccent(look[1]));
                    Theme.rememberLocally();
                    applyLanguage(u, look[2], pickedOnLoginScreen);
                } catch (Exception ex) {
                    System.err.println("Theme not loaded: " + ex.getMessage());
                }
                I18n.setPersister(l -> saveLanguage(u, l));
                Avatars.load(List.of(u.id()), null);
                openWindow(u);
            }
        }.execute();
    }

    /**
     * The user's saved language wins, unless they just picked one on the login screen (or never chose):
     * then the current one is kept and saved for them.
     */
    private static void applyLanguage(User u, String saved, boolean pickedOnLoginScreen) {
        if (saved != null && !pickedOnLoginScreen) {
            I18n.set(I18n.Language.parse(saved));
            I18n.rememberLocally(I18n.language());
        } else if (saved == null || !saved.equalsIgnoreCase(I18n.language().code)) {
            saveLanguage(u, I18n.language());
        }
    }

    private static void saveLanguage(User u, I18n.Language l) {
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                new UserDao().saveLanguage(u.id(), l.code);
                return null;
            }
            @Override protected void done() {
                try {
                    get();
                } catch (Exception ex) {
                    System.err.println("Language not saved: " + ex.getMessage());
                }
            }
        }.execute();
    }

    private static void openWindow(User u) {
        if (u.role() == Role.MANAGER) {
            ManagerApp.open(u);
            return;
        }
        if (u.role() == Role.STUDENT) {
            StudentApp.open(u);
            return;
        }
        if (u.role() == Role.DEPT_MANAGER) {
            ui.department.DepartmentApp.open(u);
            return;
        }
        if (u.role() == Role.ADMIN) {
            AdminApp.open(u);
            return;
        }
        if (u.role() == Role.SUPPORT) {
            ui.support.SupportApp.open(u);
            return;
        }
        throw new IllegalStateException("Unknown role: " + u.role());      // never open the admin space by default
    }
}
