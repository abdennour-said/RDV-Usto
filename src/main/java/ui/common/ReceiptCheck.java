package ui.common;

import model.Appointment;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Insets;
import java.awt.event.KeyEvent;
import java.time.format.DateTimeFormatter;

/**
 * "Vérifier un justificatif": a manager or the administrator types the code printed under the electronic
 * seal of a student's receipt. A genuine, unchanged receipt shows its appointment (and its status now);
 * a false or altered one matches nothing. A manager only finds the appointments of the service he manages.
 */
public final class ReceiptCheck {
    private ReceiptCheck() {}

    /** @param serviceId the service whose appointments can be found; null = every service (administrator) */
    public static void show(Component parent, Integer serviceId) { show(parent, serviceId, false); }

    /**
     * @param checkIn the desk of the service: a genuine receipt of today can be marked "En cours" (the student
     *                has arrived). A QR scanner types the code and presses Enter: the check starts by itself.
     */
    public static void show(Component parent, Integer serviceId, boolean checkIn) {
        JDialog d = new JDialog(SwingUtilities.getWindowAncestor(parent), I18n.t("Vérifier un justificatif"),
                JDialog.ModalityType.APPLICATION_MODAL);
        JPanel p = new JPanel();
        p.setBackground(Theme.SURFACE);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(BorderFactory.createEmptyBorder(24, 28, 22, 28));

        p.add(label(I18n.t("Vérifier un justificatif"), Theme.font(Font.BOLD, 20), Theme.DARK));
        p.add(Box.createVerticalStrut(6));
        p.add(label("<html><div style='width:360px'>" + I18n.t(checkIn ? "Scannez le QR code du justificatif présenté par l'étudiant, ou saisissez le code imprimé sous la signature électronique."
                : "Saisissez le code imprimé sous la signature électronique du justificatif présenté par l'étudiant.")
                + "</div></html>", Theme.font(Font.PLAIN, 13), Theme.MUTED));
        p.add(Box.createVerticalStrut(16));

        JTextField code = new JTextField();
        code.setFont(new Font(Font.MONOSPACED, Font.BOLD, 18));
        code.putClientProperty("JTextField.placeholderText", "XXXX-XXXX-XXXX");
        code.putClientProperty("JTextField.padding", new Insets(0, 12, 0, 12));
        code.getAccessibleContext().setAccessibleName(I18n.t("Code de vérification"));
        code.setComponentOrientation(java.awt.ComponentOrientation.LEFT_TO_RIGHT);     // a code reads left to right
        JButton check = Buttons.primary(I18n.t("Vérifier"));
        check.setPreferredSize(new Dimension(check.getPreferredSize().width + 8, 44));
        JPanel row = new JPanel(new BorderLayout(10, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        code.setPreferredSize(new Dimension(260, 44));
        row.add(code, BorderLayout.CENTER);
        row.add(check, BorderLayout.LINE_END);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        p.add(row);
        p.add(Box.createVerticalStrut(16));

        JPanel result = new JPanel(new BorderLayout());
        result.setOpaque(false);
        result.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(result);
        p.add(Box.createVerticalStrut(16));

        JButton close = Buttons.secondary(I18n.t("Fermer"));
        close.addActionListener(e -> d.dispose());
        JPanel end = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        end.setOpaque(false);
        end.setAlignmentX(Component.LEFT_ALIGNMENT);
        end.add(close);
        p.add(end);

        Runnable[] again = new Runnable[1];
        Runnable verify = () -> {
            String typed = code.getText();
            check.setEnabled(false);
            new SwingWorker<Appointment, Void>() {
                @Override protected Appointment doInBackground() throws Exception { return new dao.ReceiptCodes().find(typed, serviceId); }
                @Override protected void done() {
                    check.setEnabled(true);
                    result.removeAll();
                    try {
                        Appointment a = get();
                        result.add(a == null ? bad(dao.ReceiptCodes.normalize(typed).length() != 12)
                                : good(a, checkIn ? again[0] : null), BorderLayout.CENTER);
                        code.selectAll();                                 // the next scan replaces this code
                    } catch (Exception ex) {
                        result.add(label(I18n.t("La vérification a échoué. Vérifiez la connexion à la base de données."),
                                Theme.font(Font.PLAIN, 13), Theme.ERROR), BorderLayout.CENTER);
                    }
                    d.pack();
                    result.revalidate();
                    result.repaint();
                }
            }.execute();
        };
        again[0] = verify;
        check.addActionListener(e -> verify.run());
        code.addActionListener(e -> verify.run());

        d.setContentPane(p);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.pack();
        d.setSize(Math.max(d.getWidth(), 480), d.getHeight());
        d.setLocationRelativeTo(parent);
        SwingUtilities.invokeLater(code::requestFocusInWindow);
        d.setVisible(true);
    }

    /** A genuine receipt: its appointment as it is now; at the desk ({@code refresh} not null), "Marquer l'arrivée". */
    private static JComponent good(Appointment a, Runnable refresh) {
        RoundedPanel box = new RoundedPanel(14, Theme.SUCCESS_BG, null);
        box.setLayout(new RtlBoxLayout(box, BoxLayout.Y_AXIS));
        box.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        box.add(label(I18n.t("Justificatif authentique"), Theme.font(Font.BOLD, 15), Theme.SUCCESS));
        box.add(Box.createVerticalStrut(8));
        String day = a.date().format(I18n.date("EEEE d MMMM yyyy"));
        String when = Character.toUpperCase(day.charAt(0)) + day.substring(1) + ", " + a.startTime().format(DateTimeFormatter.ofPattern("HH:mm"));
        for (String[] f : new String[][]{
                {I18n.t("Référence"), a.reference()},
                {I18n.t("Étudiant"), a.studentName()},
                {I18n.t("Service"), I18n.data(a.serviceName())},
                {I18n.t("Date"), when},
                {I18n.t("Statut actuel"), a.status().label()}}) {
            box.add(label("<html><b>" + f[0] + " :</b> " + (f[1] == null ? "—" : f[1].replace("<", "&lt;")) + "</html>", Theme.font(Font.PLAIN, 13), Theme.DARK));
            box.add(Box.createVerticalStrut(3));
        }
        if (refresh != null) {
            boolean waiting = a.status() == model.AppointmentStatus.PENDING || a.status() == model.AppointmentStatus.CONFIRMED;
            boolean today = a.date().equals(java.time.LocalDate.now());
            box.add(Box.createVerticalStrut(10));
            if (waiting && today) {
                JButton arrived = Buttons.primary(I18n.t("Marquer l'arrivée (En cours)"));
                arrived.setAlignmentX(Component.LEFT_ALIGNMENT);
                arrived.addActionListener(e -> {
                    arrived.setEnabled(false);
                    new SwingWorker<Void, Void>() {
                        @Override protected Void doInBackground() throws Exception {
                            new dao.AppointmentDao().updateStatus(a.id(), model.AppointmentStatus.IN_PROGRESS);   // no notification: the student is at the desk
                            return null;
                        }
                        @Override protected void done() {
                            try {
                                get();
                                refresh.run();                    // shows the new status
                            } catch (Exception ex) {
                                ex.printStackTrace();
                                arrived.setEnabled(true);
                            }
                        }
                    }.execute();
                });
                box.add(arrived);
            } else {
                String why = a.status() == model.AppointmentStatus.IN_PROGRESS ? I18n.t("L'arrivée de l'étudiant est déjà enregistrée.")
                        : !waiting ? I18n.t("Ce rendez-vous n'attend plus l'étudiant.")
                        : I18n.t("Ce rendez-vous n'est pas aujourd'hui : l'arrivée ne peut pas être enregistrée.");
                box.add(label(why, Theme.font(Font.BOLD, 13), a.status() == model.AppointmentStatus.IN_PROGRESS ? Theme.SUCCESS : Theme.WARNING));
            }
        }
        return box;
    }

    /** No appointment for this code: a false or altered receipt (or a typing mistake). */
    private static JComponent bad(boolean wrongLength) {
        RoundedPanel box = new RoundedPanel(14, Theme.ERROR_BG, null);
        box.setLayout(new RtlBoxLayout(box, BoxLayout.Y_AXIS));
        box.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        box.add(label(wrongLength ? I18n.t("Un code a 12 caractères (ex. K7QF-9MZD-2XAB).") : I18n.t("Aucun rendez-vous ne correspond à ce code"),
                Theme.font(Font.BOLD, 14), Theme.ERROR));
        if (!wrongLength) {
            box.add(Box.createVerticalStrut(6));
            box.add(label("<html><div style='width:360px'>" + I18n.t("Vérifiez la saisie. Sinon, le justificatif est faux, a été modifié, ou concerne un autre service.")
                    + "</div></html>", Theme.font(Font.PLAIN, 13), Theme.DARK));
        }
        return box;
    }

    private static JLabel label(String text, Font f, java.awt.Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}
