package ui.admin;

import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.AuditDao;
import dao.UserDao;
import model.User;
import ui.common.Buttons;
import ui.common.RoundedPanel;
import ui.common.ProfileAppearancePanel;
import ui.common.AccountPage;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.sql.SQLException;
import java.util.List;

/**
 * Administrator "Paramètres" ({@link AccountPage}): a banner with the role, then the sections Profil
 * (photo), the platform settings ({@link PlatformSections}: maintenance, public holidays,
 * registrations, sessions), Apparence and Sécurité (password).
 */
public class AdminSettingsScreen extends JPanel {
    private static final Color RED = Theme.ERROR;

    private final User user;
    private final UserDao userDao = new UserDao();
    private final AuditDao auditDao = new AuditDao();

    private final JPasswordField currentPw = new JPasswordField();
    private final JPasswordField newPw = new JPasswordField();
    private final JPasswordField confirmPw = new JPasswordField();
    private final JLabel passwordMsg = label(" ", Theme.font(Font.PLAIN, 13), Theme.MUTED);
    private final JButton changePassword = Buttons.primary(I18n.t("Modifier le mot de passe"));

    public AdminSettingsScreen(User user) {
        this.user = user;
        setOpaque(false);
        setLayout(new BorderLayout());
        ProfileAppearancePanel looks = new ProfileAppearancePanel(user);
        JPanel profile = AccountPage.column();
        profile.add(looks.photo());
        profile.add(Box.createVerticalStrut(16));
        profile.add(AccountPage.divider());
        profile.add(Box.createVerticalStrut(14));
        profile.add(AccountPage.note(I18n.t("Votre nom et votre e-mail sont gérés depuis l'écran Utilisateurs.")));

        JLabel scope = new JLabel(I18n.t("Tous les services"));
        JLabel rights = new JLabel(I18n.t("Gestion complète"));
        add(new AccountPage(user, I18n.t("Administration / Paramètres"), I18n.t("Paramètres"),
                I18n.t("Votre profil, les réglages de la plateforme, l'apparence et votre mot de passe."),
                I18n.t("Super administrateur"),
                List.of(new AccountPage.Fact(I18n.t("Périmètre"), scope),
                        new AccountPage.Fact(I18n.t("Droits"), rights)),
                sections(profile, looks)),
                BorderLayout.CENTER);

        changePassword.addActionListener(e -> savePassword());
    }

    /** Profil, the four platform sections ({@link PlatformSections}), Apparence, Sécurité. */
    private List<AccountPage.Section> sections(JPanel profile, ProfileAppearancePanel looks) {
        List<AccountPage.Section> list = new java.util.ArrayList<>();
        list.add(new AccountPage.Section("profile", "account", I18n.t("Profil"), I18n.t("Votre photo de profil."), profile));
        list.addAll(new PlatformSections(user).sections());
        list.add(new AccountPage.Section("appearance", "palette", I18n.t("Apparence"),
                I18n.t("Le changement s'applique tout de suite et sera retrouvé à votre prochaine connexion."), looks.appearance()));
        list.add(new AccountPage.Section("security", "lock", I18n.t("Sécurité"), I18n.t("Votre mot de passe et la connexion par Touch ID."),
                AccountPage.security(user, AccountPage.passwordForm(currentPw, newPw, confirmPw, passwordMsg, changePassword))));
        return list;
    }

    // =====================================================================
    // Password
    // =====================================================================
    private void savePassword() {
        final String current = new String(currentPw.getPassword());
        final String next = new String(newPw.getPassword());
        String confirm = new String(confirmPw.getPassword());
        if (current.isEmpty()) {
            setMessage(I18n.t("Saisissez votre mot de passe actuel."), true);
            return;
        }
        if (next.length() < 8 || !next.matches(".*[A-Za-z].*") || !next.matches(".*\\d.*")) {
            setMessage(I18n.t("8 caractères minimum, avec une lettre et un chiffre."), true);
            return;
        }
        if (!next.equals(confirm)) {
            setMessage(I18n.t("Les deux nouveaux mots de passe ne correspondent pas."), true);
            return;
        }
        if (next.equals(current)) {
            setMessage(I18n.t("Le nouveau mot de passe doit être différent de l'ancien."), true);
            return;
        }
        changePassword.setEnabled(false);
        new SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() throws Exception {
                boolean ok = userDao.changePassword(user.id(), current, next);
                if (ok) {
                    try {
                        auditDao.log(user.id(), I18n.t("Mot de passe de l'administrateur modifié : ") + user.fullName());
                    } catch (SQLException ignored) {
                        // the audit table is optional; the password was changed anyway
                    }
                }
                return ok;
            }
            @Override protected void done() {
                changePassword.setEnabled(true);
                try {
                    if (get()) {
                        currentPw.setText("");
                        newPw.setText("");
                        confirmPw.setText("");
                        setMessage(I18n.t("Votre mot de passe a été modifié."), false);
                    } else {
                        setMessage(I18n.t("Le mot de passe actuel est incorrect."), true);
                    }
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("La modification a échoué."), true);
                }
            }
        }.execute();
    }

    // =====================================================================
    // Helpers
    // =====================================================================
    private void setMessage(String text, boolean error) {
        passwordMsg.setText(text);
        passwordMsg.setForeground(error ? RED : Theme.SUCCESS);
    }





    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}