package ui.manager;

import dao.AppointmentDao;
import dao.ServiceSettingsDao;
import model.Appointment;
import model.AppointmentStatus;
import model.Closure;
import model.NotifyPrefs;
import model.ServiceRules;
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
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.Font;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * The four sections of the manager's "Paramètres" that concern their service:
 * <ul>
 *   <li>Règles de réservation: horizon, minimum notice, limit per student, cancellation deadline,
 *       automatic confirmation (enforced by {@code dao.BookingRules});</li>
 *   <li>Fermetures: periods when the service is closed (no booking those days);</li>
 *   <li>Instructions: "what to bring", shown when booking and in the confirmation;</li>
 *   <li>Notifications: which events notify this manager.</li>
 * </ul>
 */
class ServiceSettingsSections {
    private static final int MAX_INSTRUCTIONS = 600;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final User user;
    private final int serviceId;
    private final ServiceSettingsDao dao = new ServiceSettingsDao();

    // booking rules
    private final JSpinner horizon = AccountPage.spinner(60, 1, 365);
    private final JSpinner notice = AccountPage.spinner(0, 0, 168);
    private final JSpinner maxActive = AccountPage.spinner(0, 0, 20);
    private final JSpinner cancelDeadline = AccountPage.spinner(0, 0, 168);
    private final JCheckBox autoConfirm = AccountPage.check(I18n.t("Confirmer automatiquement les nouveaux rendez-vous"));
    private final JLabel rulesMsg = AccountPage.message();
    private final JButton saveRules = Buttons.primary(I18n.t("Enregistrer les règles"));

    // closures
    private final JPanel closureList = AccountPage.column();
    private final DatePickerField closureFrom = new DatePickerField(LocalDate.now(), false);
    private final DatePickerField closureTo = new DatePickerField(LocalDate.now(), false);
    private final JTextField closureReason = new JTextField();
    private final JLabel closureMsg = AccountPage.message();
    private final JButton addClosure = Buttons.primary(I18n.t("Ajouter la fermeture"));

    // instructions
    private final JTextArea instructions = new JTextArea(5, 40);
    private final JLabel instructionsCount = AccountPage.label(" ", Theme.font(Font.PLAIN, 12), Theme.MUTED);
    private final JLabel instructionsMsg = AccountPage.message();
    private final JButton saveInstructions = Buttons.primary(I18n.t("Enregistrer les instructions"));

    // notifications
    private final JCheckBox notifyBookings = AccountPage.check(I18n.t("Un étudiant prend un rendez-vous"));
    private final JCheckBox notifyCancellations = AccountPage.check(I18n.t("Un étudiant annule son rendez-vous"));
    private final JCheckBox notifyRequests = AccountPage.check(I18n.t("Un étudiant envoie une demande"));
    private final JLabel notifyMsg = AccountPage.message();
    private final JButton saveNotify = Buttons.primary(I18n.t("Enregistrer"));

    ServiceSettingsSections(User user, int serviceId) {
        this.user = user;
        this.serviceId = serviceId;
        saveRules.addActionListener(e -> saveRules());
        addClosure.addActionListener(e -> addClosure());
        saveInstructions.addActionListener(e -> saveInstructions());
        saveNotify.addActionListener(e -> saveNotify());
        instructions.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { countInstructions(); }
            @Override public void removeUpdate(DocumentEvent e) { countInstructions(); }
            @Override public void changedUpdate(DocumentEvent e) { countInstructions(); }
        });
        load();
    }

    List<AccountPage.Section> sections() {
        return List.of(
                new AccountPage.Section("rules", "availabilities", I18n.t("Règles de réservation"),
                        I18n.t("Quand et comment les étudiants peuvent réserver dans votre service."), rulesBody()),
                new AccountPage.Section("closures", "appointments", I18n.t("Fermetures"),
                        I18n.t("Les jours où le service est exceptionnellement fermé : personne ne peut réserver."), closuresBody()),
                new AccountPage.Section("instructions", "help", I18n.t("Instructions"),
                        I18n.t("Ce que l'étudiant doit apporter ou savoir avant de venir."), instructionsBody()),
                new AccountPage.Section("notify", "notifications", I18n.t("Notifications"),
                        I18n.t("Les événements qui vous envoient une notification."), notifyBody()));
    }

    // =====================================================================
    // Bodies
    // =====================================================================
    private JComponent rulesBody() {
        JPanel p = AccountPage.column();
        p.add(AccountPage.settingRow(I18n.t("Réservation à l'avance"),
                I18n.t("Les étudiants voient et réservent les créneaux jusqu'à ce nombre de jours."), horizon, I18n.t("jours")));
        p.add(gap());
        p.add(AccountPage.settingRow(I18n.t("Délai minimum"),
                I18n.t("Un créneau ne peut plus être réservé moins de ce nombre d'heures avant (0 = jusqu'au dernier moment)."), notice, I18n.t("heures")));
        p.add(gap());
        p.add(AccountPage.settingRow(I18n.t("Rendez-vous par étudiant"),
                I18n.t("Nombre maximum de rendez-vous à venir qu'un étudiant peut avoir dans votre service (0 = sans limite)."), maxActive, null));
        p.add(gap());
        p.add(AccountPage.settingRow(I18n.t("Annulation par l'étudiant"),
                I18n.t("Un étudiant peut annuler au plus tard ce nombre d'heures avant son rendez-vous (0 = à tout moment)."), cancelDeadline, I18n.t("heures")));
        p.add(gap());
        p.add(autoConfirm);
        p.add(Box.createVerticalStrut(4));
        p.add(AccountPage.note(I18n.t("Sinon, chaque nouveau rendez-vous reste « En attente » jusqu'à ce que vous le confirmiez.")));
        p.add(Box.createVerticalStrut(18));
        p.add(AccountPage.actions(rulesMsg, saveRules));
        return p;
    }

    private JComponent closuresBody() {
        JPanel p = AccountPage.column();
        p.add(AccountPage.label(I18n.t("Fermetures à venir"), Theme.font(Font.BOLD, 14), Theme.DARK));
        p.add(Box.createVerticalStrut(4));
        p.add(closureList);
        p.add(Box.createVerticalStrut(20));
        p.add(AccountPage.label(I18n.t("Ajouter une fermeture"), Theme.font(Font.BOLD, 14), Theme.DARK));
        p.add(Box.createVerticalStrut(10));
        p.add(AccountPage.twoColumns(AccountPage.labeled(I18n.t("Du"), closureFrom), AccountPage.labeled(I18n.t("Au (inclus)"), closureTo)));
        p.add(Box.createVerticalStrut(12));
        p.add(AccountPage.field(I18n.t("Motif (visible par les étudiants)"), closureReason, I18n.t("Ex. Congé annuel, formation du personnel")));
        p.add(Box.createVerticalStrut(8));
        p.add(AccountPage.note(I18n.t("Les rendez-vous déjà pris pendant cette période ne sont pas annulés : pensez à les reporter ou à prévenir les étudiants. Les jours fériés fixés par l'administration ferment aussi le service.")));
        p.add(Box.createVerticalStrut(16));
        p.add(AccountPage.actions(closureMsg, addClosure));
        return p;
    }

    private JComponent instructionsBody() {
        JPanel p = AccountPage.column();
        instructions.putClientProperty("JTextField.placeholderText", I18n.t("Ex. Apportez votre carte d'étudiant et une copie de votre pièce d'identité. Arrivez 5 minutes en avance."));
        instructions.getAccessibleContext().setAccessibleName(I18n.t("Instructions"));
        p.add(AccountPage.area(instructions, 140));
        p.add(Box.createVerticalStrut(6));
        p.add(instructionsCount);
        p.add(Box.createVerticalStrut(8));
        p.add(AccountPage.note(I18n.t("L'étudiant voit ce texte avant de confirmer sa réservation, dans la notification de confirmation, et dans les réponses de Maw3idi. Laissez vide pour ne rien afficher.")));
        p.add(Box.createVerticalStrut(16));
        p.add(AccountPage.actions(instructionsMsg, saveInstructions));
        countInstructions();
        return p;
    }

    private JComponent notifyBody() {
        JPanel p = AccountPage.column();
        p.add(notifyBookings);
        p.add(Box.createVerticalStrut(10));
        p.add(notifyCancellations);
        p.add(Box.createVerticalStrut(10));
        p.add(notifyRequests);
        p.add(Box.createVerticalStrut(10));
        p.add(AccountPage.note(I18n.t("Ce choix ne concerne que vous : les autres responsables du service gardent leurs propres réglages. Les annonces de l'administration arrivent toujours.")));
        p.add(Box.createVerticalStrut(16));
        p.add(AccountPage.actions(notifyMsg, saveNotify));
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
    private record Loaded(ServiceRules rules, List<Closure> closures, NotifyPrefs prefs) {}

    private void load() {
        new SwingWorker<Loaded, Void>() {
            @Override protected Loaded doInBackground() throws Exception {
                return new Loaded(dao.rules(serviceId), dao.closures(serviceId), dao.notifyPrefs(user.id()));
            }
            @Override protected void done() {
                try {
                    Loaded l = get();
                    ServiceRules r = l.rules();
                    horizon.setValue(r.horizonDays());
                    notice.setValue(r.minNoticeHours());
                    maxActive.setValue(r.maxActive());
                    cancelDeadline.setValue(r.cancelDeadlineHours());
                    autoConfirm.setSelected(r.autoConfirm());
                    instructions.setText(r.instructions() == null ? "" : r.instructions());
                    showClosures(l.closures());
                    notifyBookings.setSelected(l.prefs().bookings());
                    notifyCancellations.setSelected(l.prefs().cancellations());
                    notifyRequests.setSelected(l.prefs().requests());
                } catch (Exception ex) {
                    ex.printStackTrace();
                    AccountPage.setMessage(rulesMsg, I18n.t("Impossible de charger les réglages du service."), true);
                }
            }
        }.execute();
    }

    private void saveRules() {
        int h = (Integer) horizon.getValue(), n = (Integer) notice.getValue(), m = (Integer) maxActive.getValue(),
                c = (Integer) cancelDeadline.getValue();
        boolean auto = autoConfirm.isSelected();
        if (n >= h * 24) {
            AccountPage.setMessage(rulesMsg, I18n.t("Le délai minimum doit être plus court que la période de réservation."), true);
            return;
        }
        run(saveRules, rulesMsg, () -> dao.saveRules(serviceId, h, n, m, c, auto), I18n.t("Règles enregistrées. Elles s'appliquent aux prochaines réservations."));
    }

    private void saveInstructions() {
        String t = instructions.getText();
        if (t.length() > MAX_INSTRUCTIONS) {
            AccountPage.setMessage(instructionsMsg, I18n.f("{0} caractères au maximum.", MAX_INSTRUCTIONS), true);
            return;
        }
        run(saveInstructions, instructionsMsg, () -> dao.saveInstructions(serviceId, t),
                t.isBlank() ? I18n.t("Instructions supprimées.") : I18n.t("Instructions enregistrées."));
    }

    private void saveNotify() {
        NotifyPrefs p = new NotifyPrefs(notifyBookings.isSelected(), notifyCancellations.isSelected(), notifyRequests.isSelected());
        run(saveNotify, notifyMsg, () -> dao.saveNotifyPrefs(user.id(), p), I18n.t("Préférences enregistrées."));
    }

    private void addClosure() {
        LocalDate from = closureFrom.getDate(), to = closureTo.getDate();
        String reason = closureReason.getText().strip();
        String problem = null;
        if (from == null || to == null) problem = I18n.t("Choisissez les deux dates.");
        else if (from.isBefore(LocalDate.now())) problem = I18n.t("La fermeture ne peut pas commencer dans le passé.");
        else if (to.isBefore(from)) problem = I18n.t("La date de fin doit être après la date de début.");
        else if (reason.isEmpty()) problem = I18n.t("Indiquez le motif : les étudiants le verront.");
        else if (reason.length() > 120) problem = I18n.t("Motif trop long (120 caractères au maximum).");
        if (problem != null) {
            AccountPage.setMessage(closureMsg, problem, true);
            return;
        }
        addClosure.setEnabled(false);
        new SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() throws Exception {
                dao.addClosure(serviceId, from, to, reason);
                int booked = 0;                                    // appointments already taken in that period
                for (Appointment a : new AppointmentDao().findByService(serviceId)) {
                    if ((a.status() == AppointmentStatus.PENDING || a.status() == AppointmentStatus.CONFIRMED)
                            && !a.date().isBefore(from) && !a.date().isAfter(to)) booked++;
                }
                return booked;
            }
            @Override protected void done() {
                addClosure.setEnabled(true);
                try {
                    int booked = get();
                    closureReason.setText("");
                    AccountPage.setMessage(closureMsg, booked == 0 ? I18n.t("Fermeture ajoutée.")
                            : I18n.f("Fermeture ajoutée. Attention : {0} rendez-vous déjà pris pendant cette période.", booked), false);
                    if (booked > 0) closureMsg.setForeground(Theme.WARNING);
                    reloadClosures();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    AccountPage.setMessage(closureMsg, I18n.t("L'enregistrement a échoué."), true);
                }
            }
        }.execute();
    }

    private void reloadClosures() {
        new SwingWorker<List<Closure>, Void>() {
            @Override protected List<Closure> doInBackground() throws Exception { return dao.closures(serviceId); }
            @Override protected void done() {
                try {
                    showClosures(get());
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            }
        }.execute();
    }

    private void showClosures(List<Closure> list) {
        closureList.removeAll();
        if (list.isEmpty()) {
            closureList.add(AccountPage.label(I18n.t("Aucune fermeture prévue."), Theme.font(Font.PLAIN, 13), Theme.MUTED));
        }
        for (Closure c : list) {
            String when = c.start().equals(c.end()) ? I18n.f("Le {0}", c.start().format(DAY))
                    : I18n.f("Du {0} au {1}", c.start().format(DAY), c.end().format(DAY));
            JButton remove = AccountPage.link(I18n.t("Supprimer"));
            remove.getAccessibleContext().setAccessibleName(I18n.t("Supprimer la fermeture ") + when);
            remove.addActionListener(e -> {
                if (JOptionPane.showConfirmDialog(closureList, I18n.t("Supprimer cette fermeture ?") + "\n" + when + " · " + c.reason(),
                        I18n.t("Confirmation"), JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
                run(remove, closureMsg, () -> dao.deleteClosure(c.id(), serviceId), I18n.t("Fermeture supprimée."), this::reloadClosures);
            });
            closureList.add(AccountPage.listRow(when, c.reason(), remove));
        }
        closureList.revalidate();
        closureList.repaint();
    }

    private void countInstructions() {
        int n = instructions.getText().length();
        instructionsCount.setText(n + " / " + MAX_INSTRUCTIONS);
        instructionsCount.setForeground(n > MAX_INSTRUCTIONS ? Theme.ERROR : Theme.MUTED);
    }

    // =====================================================================
    // Saving in the background
    // =====================================================================
    private interface Job { void run() throws Exception; }

    private void run(JButton button, JLabel msg, Job job, String okText) { run(button, msg, job, okText, null); }

    private void run(JButton button, JLabel msg, Job job, String okText, Runnable after) {
        button.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                job.run();
                return null;
            }
            @Override protected void done() {
                button.setEnabled(true);
                try {
                    get();
                    AccountPage.setMessage(msg, okText, false);
                    if (after != null) after.run();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    AccountPage.setMessage(msg, I18n.t("L'enregistrement a échoué."), true);
                }
            }
        }.execute();
    }
}
