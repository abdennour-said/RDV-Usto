package ui.admin;

import dao.AuditDao;
import dao.PlatformDao;
import model.Holiday;
import model.PlatformSettings;
import model.User;
import ui.common.AccountPage;
import ui.common.Buttons;
import ui.common.DatePickerField;
import ui.common.I18n;
import ui.common.Theme;

import javax.swing.Box;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import java.awt.Font;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * The four sections of the administrator's "Paramètres" that concern the whole platform:
 * <ul>
 *   <li>Maintenance: only administrators can sign in, with a message on the login screen;</li>
 *   <li>Jours fériés: days when every service is closed;</li>
 *   <li>Inscriptions: students may create their account or not, and with which e-mail domains;</li>
 *   <li>Sessions: sign out after inactivity, lock after several wrong passwords.</li>
 * </ul>
 * Every change is written to the audit log.
 */
class PlatformSections {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Algerian public holidays with a fixed date (the religious ones move every year: added by hand). */
    private static final Object[][] NATIONAL = {
            {MonthDay.of(1, 1), "Nouvel an"},
            {MonthDay.of(1, 12), "Yennayer (Nouvel an amazigh)"},
            {MonthDay.of(5, 1), "Fête du travail"},
            {MonthDay.of(7, 5), "Fête de l'indépendance"},
            {MonthDay.of(11, 1), "Anniversaire du déclenchement de la Révolution"}};

    private final User user;
    private final PlatformDao dao = new PlatformDao();
    private final AuditDao audit = new AuditDao();
    private boolean loaded;

    // maintenance
    private final JCheckBox maintenance = AccountPage.check(I18n.t("Mettre la plateforme en maintenance"));
    private final JTextArea maintenanceMessage = new JTextArea(3, 40);
    private final JLabel maintenanceMsg = AccountPage.message();
    private final JButton saveMaintenance = Buttons.primary(I18n.t("Enregistrer"));

    // holidays
    private final JPanel holidayList = AccountPage.column();
    private final DatePickerField holidayDay = new DatePickerField(LocalDate.now(), false);
    private final JTextField holidayName = new JTextField();
    private final JLabel holidayMsg = AccountPage.message();
    private final JButton addHoliday = Buttons.primary(I18n.t("Ajouter le jour férié"));
    private final JButton addNational = Buttons.secondary(I18n.t("Ajouter les fêtes nationales"));

    // registrations
    private final JCheckBox registrationOpen = AccountPage.check(I18n.t("Les étudiants peuvent créer leur compte eux-mêmes"));
    private final JTextField domains = AccountPage.latinField();
    private final JLabel registrationMsg = AccountPage.message();
    private final JButton saveRegistration = Buttons.primary(I18n.t("Enregistrer"));

    // sessions
    private final JSpinner idle = AccountPage.spinner(0, 0, 480);
    private final JSpinner maxFailed = AccountPage.spinner(5, 0, 20);
    private final JSpinner lockMinutes = AccountPage.spinner(15, 1, 1440);
    private final JLabel sessionsMsg = AccountPage.message();
    private final JButton saveSessions = Buttons.primary(I18n.t("Enregistrer"));

    PlatformSections(User user) {
        this.user = user;
        saveMaintenance.addActionListener(e -> save(saveMaintenance, maintenanceMsg,
                maintenance.isSelected() ? "Maintenance activée" : "Maintenance désactivée",
                maintenance.isSelected() ? I18n.t("Maintenance activée : seuls les administrateurs peuvent se connecter.")
                                         : I18n.t("Maintenance désactivée : tout le monde peut se connecter.")));
        saveRegistration.addActionListener(e -> {
            if (domains.getText().isBlank()) {
                AccountPage.setMessage(registrationMsg, I18n.t("Indiquez au moins un domaine (ex. univ-usto.dz)."), true);
                return;
            }
            save(saveRegistration, registrationMsg, "Inscriptions : " + (registrationOpen.isSelected() ? "ouvertes" : "fermées")
                    + " (" + domains.getText().strip() + ")", I18n.t("Réglages des inscriptions enregistrés."));
        });
        saveSessions.addActionListener(e -> save(saveSessions, sessionsMsg, "Sessions : déconnexion après " + idle.getValue()
                + " min, blocage après " + maxFailed.getValue() + " erreurs pour " + lockMinutes.getValue() + " min",
                I18n.t("Réglages des sessions enregistrés. Ils s'appliquent aux prochaines connexions.")));
        addHoliday.addActionListener(e -> addHoliday());
        addNational.addActionListener(e -> addNational());
        load();
    }

    List<AccountPage.Section> sections() {
        return List.of(
                new AccountPage.Section("identity", "departments", I18n.t("Identité"),
                        I18n.t("Le nom et le logo de l'université, sur tous les écrans."), new IdentitySection(user).body()),
                new AccountPage.Section("maintenance", "settings", I18n.t("Maintenance"),
                        I18n.t("Fermez temporairement la plateforme pendant une intervention."), maintenanceBody()),
                new AccountPage.Section("holidays", "appointments", I18n.t("Jours fériés"),
                        I18n.t("Ces jours-là, tous les services sont fermés et personne ne peut réserver."), holidaysBody()),
                new AccountPage.Section("registrations", "users", I18n.t("Inscriptions"),
                        I18n.t("Qui peut créer un compte étudiant."), registrationBody()),
                new AccountPage.Section("sessions", "audit", I18n.t("Sessions"),
                        I18n.t("Protégez les comptes laissés ouverts et les mots de passe devinés."), sessionsBody()));
    }

    // =====================================================================
    // Bodies
    // =====================================================================
    private JComponent maintenanceBody() {
        JPanel p = AccountPage.column();
        p.add(maintenance);
        p.add(Box.createVerticalStrut(4));
        p.add(AccountPage.note(I18n.t("Pendant la maintenance, seuls les administrateurs peuvent se connecter. Les personnes déjà connectées ne sont pas déconnectées.")));
        p.add(Box.createVerticalStrut(16));
        p.add(AccountPage.label(I18n.t("Message affiché sur l'écran de connexion"), Theme.font(Font.BOLD, 13), Theme.DARK));
        p.add(Box.createVerticalStrut(6));
        maintenanceMessage.getAccessibleContext().setAccessibleName(I18n.t("Message affiché sur l'écran de connexion"));
        p.add(AccountPage.area(maintenanceMessage, 90));
        p.add(Box.createVerticalStrut(16));
        p.add(AccountPage.actions(maintenanceMsg, saveMaintenance));
        return p;
    }

    private JComponent holidaysBody() {
        JPanel p = AccountPage.column();
        p.add(AccountPage.label(I18n.t("Jours fériés à venir"), Theme.font(Font.BOLD, 14), Theme.DARK));
        p.add(Box.createVerticalStrut(4));
        p.add(holidayList);
        p.add(Box.createVerticalStrut(20));
        p.add(AccountPage.label(I18n.t("Ajouter un jour férié"), Theme.font(Font.BOLD, 14), Theme.DARK));
        p.add(Box.createVerticalStrut(10));
        p.add(AccountPage.twoColumns(AccountPage.labeled(I18n.t("Date"), holidayDay),
                AccountPage.field(I18n.t("Nom"), holidayName, I18n.t("Ex. Aïd el-Fitr"))));
        p.add(Box.createVerticalStrut(8));
        p.add(AccountPage.note(I18n.t("« Ajouter les fêtes nationales » ajoute les fêtes à date fixe des douze prochains mois. Les fêtes religieuses changent chaque année : ajoutez-les une par une.")));
        p.add(Box.createVerticalStrut(16));
        // "Ajouter les fêtes nationales" sits next to "Ajouter le jour férié"
        addNational.setPreferredSize(new java.awt.Dimension(addNational.getPreferredSize().width + 8, 42));
        JPanel row = AccountPage.actions(holidayMsg, addHoliday);
        JPanel end = (JPanel) ((java.awt.BorderLayout) row.getLayout()).getLayoutComponent(java.awt.BorderLayout.LINE_END);
        end.add(addNational, 0);
        end.add(Box.createHorizontalStrut(10), 1);
        p.add(row);
        return p;
    }

    private JComponent registrationBody() {
        JPanel p = AccountPage.column();
        p.add(registrationOpen);
        p.add(Box.createVerticalStrut(4));
        p.add(AccountPage.note(I18n.t("Fermées, le lien « Créer un compte » de l'écran de connexion affiche que les inscriptions sont fermées. Vous pouvez toujours créer des comptes dans Utilisateurs.")));
        p.add(Box.createVerticalStrut(16));
        p.add(AccountPage.field(I18n.t("Domaines d'e-mail acceptés"), domains, "univ-usto.dz"));
        p.add(Box.createVerticalStrut(6));
        p.add(AccountPage.note(I18n.t("Séparez plusieurs domaines par une virgule. Ex. univ-usto.dz, etu.univ-usto.dz")));
        p.add(Box.createVerticalStrut(16));
        p.add(AccountPage.actions(registrationMsg, saveRegistration));
        return p;
    }

    private JComponent sessionsBody() {
        JPanel p = AccountPage.column();
        p.add(AccountPage.settingRow(I18n.t("Déconnexion automatique"),
                I18n.t("Déconnecte après ce nombre de minutes sans activité (0 = jamais). Utile sur les ordinateurs partagés."), idle, I18n.t("minutes")));
        p.add(gap());
        p.add(AccountPage.settingRow(I18n.t("Mots de passe erronés"),
                I18n.t("Après ce nombre d'erreurs à la suite, le compte est bloqué (0 = jamais)."), maxFailed, null));
        p.add(gap());
        p.add(AccountPage.settingRow(I18n.t("Durée du blocage"),
                I18n.t("Le compte se débloque tout seul après cette durée."), lockMinutes, I18n.t("minutes")));
        p.add(Box.createVerticalStrut(18));
        p.add(AccountPage.actions(sessionsMsg, saveSessions));
        return p;
    }

    private static java.awt.Component gap() {
        JPanel g = AccountPage.column();
        g.add(Box.createVerticalStrut(14));
        g.add(AccountPage.divider());
        g.add(Box.createVerticalStrut(14));
        return g;
    }

    // =====================================================================
    // Data
    // =====================================================================
    private record Loaded(PlatformSettings settings, List<Holiday> holidays) {}

    private void load() {
        new SwingWorker<Loaded, Void>() {
            @Override protected Loaded doInBackground() throws Exception {
                return new Loaded(dao.settings(), dao.holidays());
            }
            @Override protected void done() {
                try {
                    Loaded l = get();
                    PlatformSettings s = l.settings();
                    maintenance.setSelected(s.maintenance());
                    maintenanceMessage.setText(s.maintenanceMessage());
                    registrationOpen.setSelected(s.registrationOpen());
                    domains.setText(String.join(", ", s.domains()));
                    idle.setValue(s.idleLogoutMinutes());
                    maxFailed.setValue(s.maxFailedLogins());
                    lockMinutes.setValue(Math.max(1, s.lockoutMinutes()));
                    showHolidays(l.holidays());
                    loaded = true;
                } catch (Exception ex) {
                    ex.printStackTrace();
                    AccountPage.setMessage(maintenanceMsg, I18n.t("Impossible de charger les réglages de la plateforme."), true);
                }
            }
        }.execute();
    }

    /** Every platform setting is saved together, from what the four sections show. */
    private PlatformSettings fromControls() {
        return new PlatformSettings(maintenance.isSelected(), maintenanceMessage.getText(), registrationOpen.isSelected(),
                domains.getText(), (Integer) idle.getValue(), (Integer) maxFailed.getValue(), (Integer) lockMinutes.getValue());
    }

    private void save(JButton button, JLabel msg, String auditText, String okText) {
        if (!loaded) {
            AccountPage.setMessage(msg, I18n.t("Les réglages ne sont pas encore chargés."), true);
            return;
        }
        PlatformSettings s = fromControls();
        button.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                dao.save(s);
                logQuietly(auditText);
                return null;
            }
            @Override protected void done() {
                button.setEnabled(true);
                try {
                    get();
                    AccountPage.setMessage(msg, okText, false);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    AccountPage.setMessage(msg, I18n.t("L'enregistrement a échoué."), true);
                }
            }
        }.execute();
    }

    private void addHoliday() {
        LocalDate d = holidayDay.getDate();
        String name = holidayName.getText().strip();
        if (d == null || name.isEmpty()) {
            AccountPage.setMessage(holidayMsg, I18n.t("Choisissez la date et indiquez le nom du jour férié."), true);
            return;
        }
        if (name.length() > 80) {
            AccountPage.setMessage(holidayMsg, I18n.t("Nom trop long (80 caractères au maximum)."), true);
            return;
        }
        changeHolidays(addHoliday, () -> {
            boolean added = dao.addHoliday(d, name);
            if (added) logQuietly("Jour férié ajouté : " + d.format(DAY) + " (" + name + ")");
            return added ? I18n.t("Jour férié ajouté.") : I18n.t("Ce jour est déjà dans la liste.");
        }, () -> holidayName.setText(""));
    }

    private void addNational() {
        LocalDate today = LocalDate.now();
        changeHolidays(addNational, () -> {
            int added = 0;
            for (Object[] h : NATIONAL) {
                MonthDay md = (MonthDay) h[0];
                LocalDate d = md.atYear(today.getYear());
                if (d.isBefore(today)) d = md.atYear(today.getYear() + 1);       // the next twelve months
                if (dao.addHoliday(d, I18n.t((String) h[1]))) added++;
            }
            if (added > 0) logQuietly("Fêtes nationales ajoutées : " + added);
            return added == 0 ? I18n.t("Les fêtes nationales sont déjà dans la liste.") : I18n.f("{0} fête(s) nationale(s) ajoutée(s).", added);
        }, null);
    }

    private interface HolidayJob { String run() throws Exception; }

    private void changeHolidays(JButton button, HolidayJob job, Runnable after) {
        button.setEnabled(false);
        new SwingWorker<Object[], Void>() {
            @Override protected Object[] doInBackground() throws Exception {
                String text = job.run();
                return new Object[]{text, dao.holidays()};
            }
            @Override @SuppressWarnings("unchecked") protected void done() {
                button.setEnabled(true);
                try {
                    Object[] r = get();
                    AccountPage.setMessage(holidayMsg, (String) r[0], false);
                    showHolidays((List<Holiday>) r[1]);
                    if (after != null) after.run();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    AccountPage.setMessage(holidayMsg, I18n.t("L'enregistrement a échoué."), true);
                }
            }
        }.execute();
    }

    private void showHolidays(List<Holiday> list) {
        holidayList.removeAll();
        if (list.isEmpty()) holidayList.add(AccountPage.label(I18n.t("Aucun jour férié prévu."), Theme.font(Font.PLAIN, 13), Theme.MUTED));
        for (Holiday h : list) {
            String day = h.day().format(I18n.date("EEEE d MMMM yyyy"));
            day = Character.toUpperCase(day.charAt(0)) + day.substring(1);
            JButton remove = AccountPage.link(I18n.t("Supprimer"));
            remove.getAccessibleContext().setAccessibleName(I18n.t("Supprimer le jour férié ") + h.name());
            remove.addActionListener(e -> {
                if (JOptionPane.showConfirmDialog(holidayList, I18n.t("Supprimer ce jour férié ?") + "\n" + h.name(),
                        I18n.t("Confirmation"), JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
                changeHolidays(remove, () -> {
                    dao.deleteHoliday(h.day());
                    logQuietly("Jour férié supprimé : " + h.day().format(DAY) + " (" + h.name() + ")");
                    return I18n.t("Jour férié supprimé.");
                }, null);
            });
            holidayList.add(AccountPage.listRow(h.name(), day, remove));
        }
        holidayList.revalidate();
        holidayList.repaint();
    }

    private void logQuietly(String text) {
        try {
            audit.log(user.id(), text);
        } catch (Exception ignored) {
            // the audit table is optional: the change itself is saved
        }
    }
}
