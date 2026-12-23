package ui.manager;

import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.ServiceDao;
import dao.UserDao;
import model.Service;
import model.StudentProfile;
import model.User;
import ui.common.Buttons;
import ui.common.RoundedPanel;
import ui.common.ProfileAppearancePanel;
import ui.common.AccountPage;
import ui.common.Theme;
import ui.common.TopBar;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Insets;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Manager "Paramètres" ({@link AccountPage}): a banner with the service managed, then the sections
 * Profil (photo and contact details), the settings of the service ({@link ServiceSettingsSections}:
 * booking rules, closures, instructions, notifications), Apparence and Sécurité (password).
 */
public class SettingsScreen extends JPanel {
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private static final Color RED = Theme.ERROR;

    private record Loaded(StudentProfile profile, Service service) {}

    private final User user;
    private final UserDao userDao = new UserDao();
    private final ServiceDao serviceDao = new ServiceDao();

    private final JLabel nameValue = value();
    private final JLabel emailValue = value();
    private final JLabel roleValue = value();
    private final JLabel serviceValue = value();
    private final JLabel placeValue = value();
    private final JLabel durationValue = value();

    private final JTextField phone = AccountPage.latinField();
    private final JTextField personalEmail = AccountPage.latinField();
    private final JPasswordField currentPw = new JPasswordField();
    private final JPasswordField newPw = new JPasswordField();
    private final JPasswordField confirmPw = new JPasswordField();

    private final JLabel profileMsg = message();
    private final JLabel passwordMsg = message();
    private final JButton save = Buttons.primary(I18n.t("Enregistrer les modifications"));
    private final JButton changePassword = Buttons.primary(I18n.t("Modifier le mot de passe"));

    public SettingsScreen(User user) {
        this.user = user;
        setOpaque(false);
        setLayout(new BorderLayout());
        ProfileAppearancePanel looks = new ProfileAppearancePanel(user);
        boolean support = user.role() == model.Role.SUPPORT;          // the support team has no service
        add(new AccountPage(user, support ? I18n.t("Support / Paramètres") : Crumbs.t("Mon service / Paramètres"), I18n.t("Paramètres"),
                support ? I18n.t("Votre profil, l'apparence et votre mot de passe.")
                        : I18n.t("Votre profil, les règles de votre service, l'apparence et votre mot de passe."),
                TopBar.roleLabel(user.role()),
                support ? List.of()
                        : List.of(new AccountPage.Fact(I18n.t("Service"), serviceValue),
                        new AccountPage.Fact(I18n.t("Lieu du service"), placeValue),
                        new AccountPage.Fact(I18n.t("Durée d'un rendez-vous"), durationValue)),
                sections(looks)),
                BorderLayout.CENTER);

        save.addActionListener(e -> saveContact());
        changePassword.addActionListener(e -> savePassword());
        load();
    }

    /** Profil, the four sections about the service (when the manager has one), Apparence, Sécurité. */
    private List<AccountPage.Section> sections(ProfileAppearancePanel looks) {
        List<AccountPage.Section> list = new java.util.ArrayList<>();
        list.add(new AccountPage.Section("profile", "account", I18n.t("Profil"),
                I18n.t("Votre photo et vos coordonnées."), profileSection(looks)));
        if (user.serviceId() != null) list.addAll(new ServiceSettingsSections(user, user.serviceId()).sections());
        list.add(new AccountPage.Section("appearance", "palette", I18n.t("Apparence"),
                I18n.t("Le changement s'applique tout de suite et sera retrouvé à votre prochaine connexion."), looks.appearance()));
        list.add(new AccountPage.Section("security", "lock", I18n.t("Sécurité"),
                I18n.t("Votre mot de passe et la connexion par Touch ID."),
                AccountPage.security(user, AccountPage.passwordForm(currentPw, newPw, confirmPw, passwordMsg, changePassword))));
        return list;
    }

    /** "Profil": photo, then the contact details the manager can change. */
    private JPanel profileSection(ProfileAppearancePanel looks) {
        JPanel p = AccountPage.column();
        p.add(looks.photo());
        p.add(Box.createVerticalStrut(16));
        p.add(AccountPage.divider());
        p.add(Box.createVerticalStrut(18));
        p.add(AccountPage.label(I18n.t("Coordonnées"), Theme.font(Font.BOLD, 14), Theme.DARK));
        p.add(Box.createVerticalStrut(2));
        p.add(AccountPage.note(user.role() == model.Role.SUPPORT
                ? I18n.t("Votre nom et votre e-mail sont gérés par l'administration.")
                : I18n.t("Votre nom, votre e-mail et votre service sont gérés par l'administration.")));
        p.add(Box.createVerticalStrut(14));
        p.add(AccountPage.twoColumns(AccountPage.field(I18n.t("Téléphone"), phone, I18n.t("Ex. 0550 00 00 00")),
                AccountPage.field(I18n.t("E-mail personnel"), personalEmail, I18n.t("Ex. nom@exemple.com"))));
        p.add(Box.createVerticalStrut(18));
        p.add(AccountPage.actions(profileMsg, save));
        return p;
    }

    // ---------- Data ----------
    private void load() {
        new SwingWorker<Loaded, Void>() {
            @Override protected Loaded doInBackground() throws Exception {
                Service s = user.serviceId() == null ? null : serviceDao.findById(user.serviceId());
                return new Loaded(userDao.profile(user.id()), s);
            }
            @Override protected void done() {
                try {
                    Loaded l = get();
                    StudentProfile p = l.profile();
                    nameValue.setText(dash(p == null ? user.fullName() : p.fullName()));
                    emailValue.setText(dash(p == null ? user.email() : p.email()));
                    roleValue.setText(TopBar.roleLabel(user.role()));
                    serviceValue.setText(l.service() == null ? "—" : dash(I18n.data(l.service().name())));
                    placeValue.setText(l.service() == null ? "—" : dash(I18n.data(l.service().location())));
                    durationValue.setText(l.service() == null ? "—" : l.service().durationMin() + I18n.t(" minutes"));
                    if (p != null) {
                        phone.setText(p.phone() == null ? "" : p.phone());
                        personalEmail.setText(p.personalEmail() == null ? "" : p.personalEmail());
                    }
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(profileMsg, I18n.t("Impossible de charger vos informations."), true);
                }
            }
        }.execute();
    }

    private void saveContact() {
        String digits = phone.getText().replaceAll("\\s", "");
        String mail = personalEmail.getText().trim();
        if (!digits.isEmpty() && !digits.matches("0\\d{9}")) {
            setMessage(profileMsg, I18n.t("Numéro de téléphone invalide (ex. 0550 00 00 00)."), true);
            return;
        }
        if (!mail.isEmpty() && !EMAIL.matcher(mail).matches()) {
            setMessage(profileMsg, I18n.t("Adresse e-mail personnelle invalide."), true);
            return;
        }
        final String formatted = digits.length() == 10
                ? digits.substring(0, 4) + " " + digits.substring(4, 6) + " "
                  + digits.substring(6, 8) + " " + digits.substring(8, 10)
                : digits;
        save.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                userDao.updateContact(user.id(), formatted, mail);
                return null;
            }
            @Override protected void done() {
                save.setEnabled(true);
                try {
                    get();
                    phone.setText(formatted);
                    setMessage(profileMsg, I18n.t("Vos coordonnées ont été enregistrées."), false);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(profileMsg, I18n.t("L'enregistrement a échoué."), true);
                }
            }
        }.execute();
    }

    private void savePassword() {
        final String current = new String(currentPw.getPassword());
        final String next = new String(newPw.getPassword());
        String confirm = new String(confirmPw.getPassword());
        if (current.isEmpty()) {
            setMessage(passwordMsg, I18n.t("Saisissez votre mot de passe actuel."), true);
            return;
        }
        if (next.length() < 8 || !next.matches(".*[A-Za-z].*") || !next.matches(".*\\d.*")) {
            setMessage(passwordMsg, I18n.t("8 caractères minimum, avec une lettre et un chiffre."), true);
            return;
        }
        if (!next.equals(confirm)) {
            setMessage(passwordMsg, I18n.t("Les deux nouveaux mots de passe ne correspondent pas."), true);
            return;
        }
        if (next.equals(current)) {
            setMessage(passwordMsg, I18n.t("Le nouveau mot de passe doit être différent de l'ancien."), true);
            return;
        }
        changePassword.setEnabled(false);
        new SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() throws Exception {
                return userDao.changePassword(user.id(), current, next);
            }
            @Override protected void done() {
                changePassword.setEnabled(true);
                try {
                    if (get()) {
                        currentPw.setText("");
                        newPw.setText("");
                        confirmPw.setText("");
                        setMessage(passwordMsg, I18n.t("Votre mot de passe a été modifié."), false);
                    } else {
                        setMessage(passwordMsg, I18n.t("Le mot de passe actuel est incorrect."), true);
                    }
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(passwordMsg, I18n.t("La modification a échoué."), true);
                }
            }
        }.execute();
    }

    // ---------- Small helpers ----------
    private static void setMessage(JLabel l, String text, boolean error) {
        l.setText(text);
        l.setForeground(error ? RED : Theme.SUCCESS);
    }

    private static String dash(String s) { return s == null || s.isBlank() ? "—" : s; }








    private static JLabel value() { return label("…", Theme.font(Font.BOLD, 14), Theme.DARK); }

    private static JLabel message() { return label(" ", Theme.font(Font.PLAIN, 13), Theme.MUTED); }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}