package ui.student;

import ui.common.Feedback;
import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.UserDao;
import model.StudentProfile;
import model.User;
import ui.common.Buttons;
import ui.common.PageHeader;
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

public class MyAccountScreen extends JPanel {
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");

    private final User user;
    private final UserDao dao = new UserDao();

    private final JLabel nameValue = value();
    private final JLabel numberValue = value();
    private final JLabel facultyValue = value();
    private final JLabel levelValue = value();
    private final JLabel emailValue = value();

    private final JTextField phone = AccountPage.latinField();
    private final JTextField personalEmail = AccountPage.latinField();
    private final JPasswordField currentPw = new JPasswordField();
    private final JPasswordField newPw = new JPasswordField();
    private final JPasswordField confirmPw = new JPasswordField();

    private final JLabel profileMsg = message();
    private final JLabel passwordMsg = message();
    private final JButton save = Buttons.primary(I18n.t("Enregistrer les modifications"));
    private final JButton changePassword = Buttons.primary(I18n.t("Modifier le mot de passe"));

    public MyAccountScreen(User user) {
        this.user = user;
        setOpaque(false);
        setLayout(new BorderLayout());
        ProfileAppearancePanel looks = new ProfileAppearancePanel(user);
        changePassword.setText(I18n.t("Modifier le mot de passe"));
        add(new AccountPage(user, I18n.t("Espace étudiant / Mon compte"), I18n.t("Mon compte"),
                I18n.t("Votre profil, l'apparence de l'application et votre mot de passe."),
                I18n.t("Étudiant"),
                List.of(new AccountPage.Fact(I18n.t("Matricule"), numberValue),
                        new AccountPage.Fact(I18n.t("Faculté"), facultyValue),
                        new AccountPage.Fact(I18n.t("Niveau"), levelValue)),
                List.of(new AccountPage.Section("profile", "account", I18n.t("Profil"),
                                I18n.t("Votre photo et vos coordonnées."), profileSection(looks)),
                        new AccountPage.Section("appearance", "palette", I18n.t("Apparence"),
                                I18n.t("Le changement s'applique tout de suite et sera retrouvé à votre prochaine connexion."), looks.appearance()),
                        new AccountPage.Section("security", "lock", I18n.t("Sécurité"),
                                I18n.t("Votre mot de passe et la connexion par Touch ID."),
                                AccountPage.security(user, AccountPage.passwordForm(currentPw, newPw, confirmPw, passwordMsg, changePassword))))),
                BorderLayout.CENTER);

        save.addActionListener(e -> saveContact());
        changePassword.addActionListener(e -> savePassword());
        loadProfile();
    }

    /** "Profil": photo, then the contact details the student can change. */
    private JPanel profileSection(ProfileAppearancePanel looks) {
        JPanel p = AccountPage.column();
        p.add(looks.photo());
        p.add(Box.createVerticalStrut(16));
        p.add(AccountPage.divider());
        p.add(Box.createVerticalStrut(18));
        p.add(AccountPage.label(I18n.t("Coordonnées"), Theme.font(Font.BOLD, 14), Theme.DARK));
        p.add(Box.createVerticalStrut(2));
        p.add(AccountPage.note(I18n.t("Votre nom, votre matricule et vos informations académiques sont gérés par l'administration.")));
        p.add(Box.createVerticalStrut(14));
        p.add(AccountPage.twoColumns(AccountPage.field(I18n.t("Téléphone"), phone, I18n.t("Ex. 0550 00 00 00")),
                AccountPage.field(I18n.t("E-mail personnel"), personalEmail, I18n.t("Ex. nom@exemple.com"))));
        p.add(Box.createVerticalStrut(18));
        p.add(AccountPage.actions(profileMsg, save));
        return p;
    }

    // ---------- Data ----------
    private void loadProfile() {
        new SwingWorker<StudentProfile, Void>() {
            @Override protected StudentProfile doInBackground() throws Exception {
                return dao.profile(user.id());
            }
            @Override protected void done() {
                try {
                    StudentProfile p = get();
                    if (p == null) return;
                    nameValue.setText(dash(p.fullName()));
                    numberValue.setText(dash(p.studentNumber()));
                    facultyValue.setText(dash(I18n.data(p.faculty())));
                    levelValue.setText(dash(I18n.data(p.studyLevel())));
                    emailValue.setText(dash(p.email()));
                    phone.setText(p.phone() == null ? "" : p.phone());
                    personalEmail.setText(p.personalEmail() == null ? "" : p.personalEmail());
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
        Feedback.busy(save, true, null);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                dao.updateContact(user.id(), formatted, mail);
                return null;
            }
            @Override protected void done() {
                Feedback.busy(save, false, null);
                try {
                    get();
                    phone.setText(formatted);
                    setMessage(profileMsg, I18n.t("Vos informations ont été enregistrées."), false);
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
        Feedback.busy(changePassword, true, null);
        new SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() throws Exception {
                return dao.changePassword(user.id(), current, next);
            }
            @Override protected void done() {
                Feedback.busy(changePassword, false, null);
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
    /** An error fades in and its form shakes "no"; a success just fades in. */
    private static void setMessage(JLabel l, String text, boolean error) {
        if (error) Feedback.error(l, text, l.getParent() instanceof javax.swing.JComponent c ? c : null);
        else {
            l.setText(text);
            Feedback.fadeIn(l, Theme.SUCCESS);
        }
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