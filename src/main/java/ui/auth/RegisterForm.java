package ui.auth;

import ui.common.A11y;

import ui.common.RtlBoxLayout;
import ui.common.I18n;
import ui.common.LanguageSwitch;
import dao.UserDao;
import model.Registration;
import ui.common.Assets;
import ui.common.Buttons;
import ui.common.RoundedPanel;
import ui.common.ScrollPage;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.regex.Pattern;

/**
 * The sign-up form. It lives inside the login window (the "Créer un compte" tab) and slides in with the
 * glass transition instead of opening another window.
 */
public class RegisterForm extends JPanel {
    /** Width of the form column (two fields per row). */
    static final int WIDTH = 460;
    private final Runnable toLogin;
    private final java.util.function.Consumer<String> created;
    private static final String[] FACULTIES = {"Informatique", "Mathématiques", "Physique", "Chimie",
            "Biologie", "Génie civil", "Génie mécanique", "Électronique", "Électrotechnique", "Architecture"};
    private static final String[] LEVELS = {"Licence 1", "Licence 2", "Licence 3", "Master 1", "Master 2", "Doctorat"};

    private final JTextField fullName = new JTextField();
    private final JTextField studentNumber = new JTextField();
    private final JTextField phone = new JTextField();
    private final JComboBox<String> faculty = new JComboBox<>();
    /** The student's academic department (item 0 = placeholder); hidden while no department exists. */
    private final JComboBox<String> department = new JComboBox<>();
    private JPanel departmentRow;
    private java.util.List<model.Department> departments = java.util.List.of();
    private final JComboBox<String> level = new JComboBox<>();
    private final JTextField email = new JTextField();
    private final JPasswordField password = new JPasswordField();
    private final JPasswordField confirm = new JPasswordField();
    private final JLabel error = label(" ", Theme.font(Font.PLAIN, 13), Theme.ERROR);
    private final JButton submit = Buttons.primary(I18n.t("Créer mon compte"));
    private final UserDao userDao = new UserDao();

    /** The administrator's settings: registrations open or closed, accepted e-mail domains. */
    private model.PlatformSettings platform = new model.PlatformSettings(false, "", true, "univ-usto.dz", 0, 0, 15);

    /**
     * @param toLogin  back to the sign-in form ("Vous avez déjà un compte ?")
     * @param created  after the account was created, with its e-mail (the sign-in form opens filled in)
     */
    public RegisterForm(Runnable toLogin, java.util.function.Consumer<String> created) {
        this.toLogin = toLogin;
        this.created = created;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        buildForm(this);
        loadPlatform();
    }

    /** The button Enter presses while this form is shown. */
    JButton submitButton() { return submit; }

    @Override public Dimension getPreferredSize() { return new Dimension(WIDTH, super.getPreferredSize().height); }

    private void buildForm(JPanel card) {
        card.add(label(I18n.t("Créer votre compte"), Theme.font(Font.BOLD, 34), Theme.DARK));
        card.add(Box.createVerticalStrut(8));
        JLabel intro = label("<html><div" + I18n.htmlAlign() + " style='width:" + (WIDTH - 90) + "px'>"
                + I18n.t("Saisissez vos informations une seule fois : elles seront réutilisées pour tous vos rendez-vous.")
                + "</div></html>", Theme.font(Font.PLAIN, 15), Theme.MUTED);
        card.add(intro);
        card.add(Box.createVerticalStrut(22));

        faculty.addItem(I18n.t("Choisir…"));
        for (String f : FACULTIES) faculty.addItem(I18n.data(f));            // shown translated, saved in French
        level.addItem(I18n.t("Choisir…"));
        for (String l : LEVELS) level.addItem(I18n.data(l));

        card.add(field(I18n.t("Nom complet *"), fullName, I18n.t("Prénom et nom")));
        card.add(row(field(I18n.t("Matricule *"), studentNumber, I18n.t("Ex. 20264518")),
                     field(I18n.t("Téléphone"), phone, I18n.t("Ex. 0550 00 00 00"))));
        card.add(row(field(I18n.t("Faculté *"), faculty, null), field(I18n.t("Niveau *"), level, null)));
        department.addItem(I18n.t("— Choisir votre département —"));
        departmentRow = field(I18n.t("Département *"), department, null);
        departmentRow.setVisible(false);                     // shown once the departments are loaded
        card.add(departmentRow);
        card.add(field(I18n.t("Adresse e-mail universitaire *"), email, "prenom.nom@univ-usto.dz"));
        card.add(row(field(I18n.t("Mot de passe *"), password, I18n.t("8 caractères minimum")),
                     field(I18n.t("Confirmer le mot de passe *"), confirm, I18n.t("Retapez le mot de passe"))));

        card.add(Box.createVerticalStrut(2));
        card.add(error);
        card.add(Box.createVerticalStrut(10));

        submit.setAlignmentX(Component.LEFT_ALIGNMENT);
        submit.setFont(Theme.font(Font.BOLD, 16));
        submit.putClientProperty("FlatLaf.style", "borderWidth: 0; arc: 14");
        submit.setPreferredSize(new Dimension(100, 50));
        submit.setMaximumSize(new Dimension(Integer.MAX_VALUE, 50));
        submit.addActionListener(e -> submit());
        card.add(submit);
        card.add(Box.createVerticalStrut(16));

        JLabel login = label(I18n.t("Vous avez déjà un compte ? Se connecter"), Theme.font(Font.BOLD, 13), Theme.ACCENT);
        login.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        login.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { toLogin.run(); }
        });
        JPanel loginRow = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        loginRow.setOpaque(false);
        loginRow.add(login);
        loginRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        loginRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 20));
        card.add(loginRow);
    }

    // ---------- Validation ----------
    private String validateForm()  {
        String name = fullName.getText().trim();
        if (name.length() < 3 || !name.contains(" ")) return I18n.t("Saisissez votre prénom et votre nom.");
        if (!studentNumber.getText().trim().matches("\\d{8,12}")) return I18n.t("Le matricule doit contenir 8 à 12 chiffres.");
        String ph = phone.getText().replaceAll("\\s", "");
        if (!ph.isEmpty() && !ph.matches("0\\d{9}")) return I18n.t("Numéro de téléphone invalide (ex. 0550 00 00 00).");
        if (faculty.getSelectedIndex() <= 0) return I18n.t("Choisissez votre faculté.");
        if (level.getSelectedIndex() <= 0) return I18n.t("Choisissez votre niveau.");
        if (!departments.isEmpty() && department.getSelectedIndex() <= 0) return I18n.t("Choisissez votre département.");
        if (!platform.registrationOpen()) return I18n.t("Les inscriptions sont fermées pour le moment. Contactez l'administration.");
        String mail = email.getText().trim();
        if (!mail.matches("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}") || !platform.emailAllowed(mail)) {
            return I18n.f("Utilisez votre adresse universitaire ({0}).", "…@" + String.join(I18n.t(" ou …@"), platform.domains()));
        }
        String pw = new String(password.getPassword());
        if (pw.length() < 8 || !pw.matches(".*[A-Za-z].*") || !pw.matches(".*\\d.*")) {
            return I18n.t("Le mot de passe doit contenir au moins 8 caractères, avec une lettre et un chiffre.");
        }
        if (!pw.equals(new String(confirm.getPassword()))) return I18n.t("Les deux mots de passe ne correspondent pas.");
        return null;
    }

    private static String formatPhone(String raw) {
        String d = raw.replaceAll("\\s", "");
        if (d.length() != 10) return d;
        return d.substring(0, 4) + " " + d.substring(4, 6) + " " + d.substring(6, 8) + " " + d.substring(8, 10);
    }

    /** Reads the administrator's settings; when registrations are closed, the form says so and is disabled. */
    private void loadPlatform() {
        new SwingWorker<model.PlatformSettings, Void>() {
            @Override protected model.PlatformSettings doInBackground() {
                try {
                    departments = new dao.DepartmentDao().active();
                    I18n.reloadDataTexts();                    // department names in Arabic / English
                } catch (Exception ex) {
                    departments = java.util.List.of();          // registration still works, without a department
                }
                return new dao.PlatformDao().settingsOrDefaults();
            }
            @Override protected void done() {
                try {
                    platform = get();
                    if (!departments.isEmpty()) {
                        for (model.Department d : departments) department.addItem(I18n.data(d.name()));
                        departmentRow.setVisible(true);
                        departmentRow.getParent().revalidate();
                    }
                    if (!platform.registrationOpen()) {
                        error.setText(I18n.t("Les inscriptions sont fermées pour le moment. Contactez l'administration."));
                        submit.setEnabled(false);
                    }
                } catch (Exception ignored) {
                    // the defaults stay
                }
            }
        }.execute();
    }

    // ---------- Submit ----------
    private void submit() {
        String problem = validateForm();
        if (problem != null) {
            error.setText(problem);
            return;
        }
        final Registration r = new Registration(
                fullName.getText().trim().replaceAll("\\s+", " "),
                studentNumber.getText().trim(),
                FACULTIES[faculty.getSelectedIndex() - 1],
                LEVELS[level.getSelectedIndex() - 1],
                formatPhone(phone.getText()),
                email.getText().trim().toLowerCase(),
                new String(password.getPassword()));
        setBusy(true);

        int di = department.getSelectedIndex() - 1;
        final Integer deptId = di >= 0 && di < departments.size() ? departments.get(di).id() : null;
        new SwingWorker<String, Void>() { // database work off the interface thread
            @Override protected String doInBackground() throws Exception {
                if (userDao.emailExists(r.email())) return I18n.t("Cette adresse e-mail est déjà utilisée.");
                if (userDao.studentNumberExists(r.studentNumber())) return I18n.t("Ce matricule est déjà enregistré.");
                userDao.createStudent(r);
                if (deptId != null) userDao.setDepartmentByEmail(r.email(), deptId);
                return null;
            }
            @Override protected void done() {
                try {
                    String err = get();
                    if (err != null) {
                        error.setText(err);
                        setBusy(false);
                        return;
                    }
                    JOptionPane.showMessageDialog(RegisterForm.this,
                            I18n.t("Votre compte a été créé. Vous pouvez maintenant vous connecter."),
                            I18n.t("Compte créé"), JOptionPane.INFORMATION_MESSAGE);
                    created.accept(r.email());
                } catch (Exception ex) {
                    ex.printStackTrace();
                    error.setText(I18n.t("Création impossible pour le moment. Réessayez."));
                    setBusy(false);
                }
            }
        }.execute();
    }

    private void setBusy(boolean busy) {
        submit.setEnabled(!busy);
        submit.setText(busy ? I18n.t("Création du compte…") : I18n.t("Créer mon compte"));
        if (busy) error.setText(" ");
    }

    // ---------- Layout helpers ----------
    private JPanel field(String title, JComponent input, String placeholder) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(label(title, Theme.font(Font.BOLD, 13), Theme.MUTED));
        p.add(Box.createVerticalStrut(6));
        if (input instanceof JTextField t) {
            if (placeholder != null) t.putClientProperty("JTextField.placeholderText", placeholder);
            t.putClientProperty("JTextField.padding", new Insets(0, 14, 0, 14));
        }
        input.setBackground(Theme.SURFACE);                  // white fields on the grey half, as on the sign-in form
        input.putClientProperty("FlatLaf.style", "arc: 14" + (input instanceof JComboBox
                ? "; buttonBackground: " + String.format("#%06X", Theme.SURFACE.getRGB() & 0xFFFFFF) : ""));
        input.setFont(Theme.font(Font.PLAIN, 15));
        input.setAlignmentX(Component.LEFT_ALIGNMENT);
        input.setPreferredSize(new Dimension(100, 46));
        input.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        p.add(input);
        p.add(Box.createVerticalStrut(14));
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
        return p;
    }

    private JPanel row(JComponent a, JComponent b) {
        JPanel r = new JPanel(new GridLayout(1, 2, 16, 0));
        r.setOpaque(false);
        r.setAlignmentX(Component.LEFT_ALIGNMENT);
        r.add(a);
        r.add(b);
        r.setMaximumSize(new Dimension(Integer.MAX_VALUE, r.getPreferredSize().height));
        return r;
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /** When the form is shown: spoken names for the fields, links usable with the keyboard. */
    @Override public void addNotify() {
        super.addNotify();
        faculty.getAccessibleContext().setAccessibleName(I18n.t("Faculté"));
        level.getAccessibleContext().setAccessibleName(I18n.t("Niveau"));
        department.getAccessibleContext().setAccessibleName(I18n.t("Département"));
        A11y.retrofit(this);
    }
}
