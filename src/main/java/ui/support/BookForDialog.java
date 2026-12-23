package ui.support;

import dao.AvailabilityDao;
import dao.BookingRuleException;
import dao.ServiceDao;
import dao.SupportDao;
import model.Appointment;
import model.Service;
import model.User;
import ui.common.Buttons;
import ui.common.I18n;
import ui.common.RtlBoxLayout;
import ui.common.Theme;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Support books an appointment for a student who calls or comes to the desk, or moves one of their
 * appointments. Only the dates and times really open are offered (the same lists as the student's booking
 * screen), and the service's rules still apply. The student is told; the audit log keeps who did it.
 */
final class BookForDialog {
    private BookForDialog() {}

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    /**
     * @param moving the appointment to move, or null to book a new one
     * @param done   run with the message to show once it is saved
     */
    static void show(Component parent, User member, int studentId, String studentName, Appointment moving,
                     java.util.function.Consumer<String> done) {
        Window owner = SwingUtilities.getWindowAncestor(parent);
        String title = moving == null ? I18n.f("Prendre un rendez-vous pour {0}", studentName)
                                      : I18n.f("Déplacer le rendez-vous {0}", moving.reference());
        JDialog d = new JDialog(owner, title, JDialog.ModalityType.APPLICATION_MODAL);

        JPanel p = new JPanel();
        p.setBackground(Theme.SURFACE);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(BorderFactory.createEmptyBorder(22, 26, 18, 26));
        p.add(label(title, Theme.font(Font.BOLD, 19), Theme.DARK));
        p.add(Box.createVerticalStrut(4));
        JLabel about = SupportUi.wrapLabel(moving == null
                ? I18n.t("Pour un étudiant qui appelle ou vient au guichet. Les règles du service s'appliquent ; l'étudiant reçoit son justificatif.")
                : I18n.t("L'étudiant est prévenu du nouvel horaire. L'ancien horaire est libéré."), 480);
        about.setFont(Theme.font(Font.PLAIN, 12));
        about.setForeground(Theme.MUTED);
        about.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(about);
        p.add(Box.createVerticalStrut(16));

        JComboBox<Service> service = new JComboBox<>();
        JComboBox<LocalDate> date = new JComboBox<>();
        JComboBox<LocalTime> time = new JComboBox<>();
        JTextField reason = new JTextField(moving == null ? "" : moving.reason(), 30);
        reason.setEnabled(moving == null);
        service.setEnabled(moving == null);
        DateTimeFormatter dayFormat = I18n.date("EEEE d MMMM yyyy");
        service.setRenderer(renderer(v -> I18n.data(((Service) v).name())));
        date.setRenderer(renderer(v -> {
            String s = ((LocalDate) v).format(dayFormat);
            return Character.toUpperCase(s.charAt(0)) + s.substring(1);
        }));
        time.setRenderer(renderer(v -> ((LocalTime) v).format(TIME)));

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        form.setAlignmentX(Component.LEFT_ALIGNMENT);
        int row = 0;
        row = field(form, row, I18n.t("Service"), service);
        row = field(form, row, I18n.t("Date"), date);
        row = field(form, row, I18n.t("Horaire"), time);
        field(form, row, I18n.t("Motif"), reason);
        form.setMaximumSize(new Dimension(Integer.MAX_VALUE, form.getPreferredSize().height));
        p.add(form);
        p.add(Box.createVerticalStrut(8));
        JLabel status = label(" ", Theme.font(Font.PLAIN, 13), Theme.MUTED);
        p.add(status);
        p.add(Box.createVerticalStrut(12));

        JButton cancel = Buttons.secondary(I18n.t("Annuler"));
        JButton ok = Buttons.primary(moving == null ? I18n.t("Prendre le rendez-vous") : I18n.t("Déplacer"));
        ok.setEnabled(false);
        cancel.addActionListener(e -> d.dispose());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        buttons.add(cancel);
        buttons.add(ok);
        p.add(buttons);

        // ---- loading the choices: services -> open dates -> free times ----
        Runnable[] loadTimes = new Runnable[1];
        Runnable loadDates = () -> {
            Service s = (Service) service.getSelectedItem();
            date.removeAllItems();
            time.removeAllItems();
            ok.setEnabled(false);
            if (s == null) return;
            status.setText(I18n.t("Chargement…"));
            new SwingWorker<List<LocalDate>, Void>() {
                @Override protected List<LocalDate> doInBackground() throws Exception {
                    return new AvailabilityDao().findOpenDates(s.id(), LocalDate.now());
                }
                @Override protected void done() {
                    try {
                        if (service.getSelectedItem() != s) return;
                        for (LocalDate x : get()) date.addItem(x);
                        status.setText(date.getItemCount() == 0 ? I18n.t("Aucune disponibilité n'est ouverte pour ce service pour le moment.") : " ");
                        loadTimes[0].run();
                    } catch (Exception ex) {
                        ex.printStackTrace();
                        status.setText(I18n.t("Impossible de charger les disponibilités."));
                    }
                }
            }.execute();
        };
        loadTimes[0] = () -> {
            Service s = (Service) service.getSelectedItem();
            LocalDate day = (LocalDate) date.getSelectedItem();
            time.removeAllItems();
            ok.setEnabled(false);
            if (s == null || day == null) return;
            new SwingWorker<List<LocalTime>, Void>() {
                @Override protected List<LocalTime> doInBackground() throws Exception {
                    return new AvailabilityDao().findFreeTimes(s.id(), day, s.durationMin());
                }
                @Override protected void done() {
                    try {
                        if (date.getSelectedItem() != day) return;
                        for (LocalTime x : get()) time.addItem(x);
                        ok.setEnabled(time.getItemCount() > 0);
                        status.setForeground(Theme.MUTED);
                        status.setText(time.getItemCount() == 0 ? I18n.t("Aucun créneau libre ce jour-là. Choisissez une autre date.") : " ");
                    } catch (Exception ex) {
                        ex.printStackTrace();
                        status.setText(I18n.t("Impossible de charger les horaires."));
                    }
                }
            }.execute();
        };
        service.addActionListener(e -> loadDates.run());
        date.addActionListener(e -> loadTimes[0].run());

        new SwingWorker<List<Service>, Void>() {
            @Override protected List<Service> doInBackground() throws Exception {
                if (moving != null) return List.of(new ServiceDao().findById(moving.serviceId()));
                return new ServiceDao().findForStudent(studentId);
            }
            @Override protected void done() {
                try {
                    for (Service s : get()) if (s != null) service.addItem(s);   // selects the first and loads its dates
                } catch (Exception ex) {
                    ex.printStackTrace();
                    status.setText(I18n.t("Impossible de charger les services."));
                }
            }
        }.execute();

        ok.addActionListener(e -> {
            Service s = (Service) service.getSelectedItem();
            LocalDate day = (LocalDate) date.getSelectedItem();
            LocalTime at = (LocalTime) time.getSelectedItem();
            if (s == null || day == null || at == null) return;
            ok.setEnabled(false);
            status.setForeground(Theme.MUTED);
            status.setText(I18n.t("Enregistrement…"));
            final String why = reason.getText();
            new SwingWorker<String, Void>() {
                @Override protected String doInBackground() throws Exception {
                    SupportDao dao = new SupportDao();
                    if (moving == null) return dao.bookFor(member, studentId, s.id(), day, at, why);
                    dao.moveFor(member, moving.id(), day, at);
                    return moving.reference();
                }
                @Override protected void done() {
                    try {
                        String ref = get();
                        d.dispose();
                        String when = day.format(DateTimeFormatter.ofPattern("dd/MM")) + " " + at.format(TIME);
                        done.accept(moving == null
                                ? I18n.f("Rendez-vous {0} pris pour l'étudiant ({1}) : il reçoit son justificatif.", ref, when)
                                : I18n.f("Rendez-vous {0} déplacé ({1}) : l'étudiant est prévenu.", ref, when));
                    } catch (Exception ex) {
                        String rule = BookingRuleException.messageOf(ex);
                        if (rule == null) ex.printStackTrace();
                        status.setForeground(Theme.ERROR);
                        status.setText(rule != null ? rule : I18n.t("L'action n'a pas pu être enregistrée."));
                        ok.setEnabled(true);
                        if (rule != null) loadTimes[0].run();         // the time was taken meanwhile: fresh list
                    }
                }
            }.execute();
        });

        d.setContentPane(p);
        d.getRootPane().setDefaultButton(ok);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.applyComponentOrientation(I18n.orientation());
        d.pack();
        d.setSize(Math.max(d.getWidth(), 560), d.getHeight());
        d.setLocationRelativeTo(owner);
        d.setVisible(true);
    }

    private static int field(JPanel form, int row, String name, JComponent field) {
        GridBagConstraints g = new GridBagConstraints();
        g.gridy = row;
        g.gridx = 0;
        g.anchor = GridBagConstraints.LINE_START;
        g.insets = new Insets(0, 0, 10, 14);
        JLabel l = label(name, Theme.font(Font.BOLD, 13), Theme.DARK);
        l.setLabelFor(field);
        form.add(l, g);
        g.gridx = 1;
        g.weightx = 1;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.insets = new Insets(0, 0, 10, 0);
        field.setFont(Theme.font(Font.PLAIN, 14));
        form.add(field, g);
        return row + 1;
    }

    private static ListCellRenderer<Object> renderer(java.util.function.Function<Object, String> text) {
        DefaultListCellRenderer r = new DefaultListCellRenderer();
        return (list, value, index, selected, focus) ->
                r.getListCellRendererComponent(list, value == null ? " " : text.apply(value), index, selected, focus);
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}
