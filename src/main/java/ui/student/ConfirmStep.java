package ui.student;

import ui.common.RtlBoxLayout;
import ui.common.I18n;
import model.User;
import ui.common.RoundedPanel;
import ui.common.ServiceIcon;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public class ConfirmStep extends JPanel {
    private static DateTimeFormatter DATE() { return I18n.date("EEEE d MMMM yyyy"); }
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static String[] LABELS() { return new String[]{I18n.t("Service"), I18n.t("Date"), I18n.t("Horaire"), I18n.t("Lieu"), I18n.t("Motif"), I18n.t("Message"), I18n.t("Étudiant")}; }   // translated each time (language can change)

    private final BookingState state;
    private final User user;
    private final JTextArea[] values = new JTextArea[LABELS().length];
    private final JLabel serviceIcon = new JLabel();
    private final JTextArea noteText = value();
    private final RoundedPanel instructionsBox = new RoundedPanel(12, Theme.SURFACE, Theme.WARM_BORDER);
    private final JTextArea instructionsText = value();
    private boolean autoConfirm;

    /** True when the chosen service confirms new appointments at once (known after {@link #refresh}). */
    public boolean autoConfirm() { return autoConfirm; }

    public ConfirmStep(BookingState state, User user) {
        this.state = state;
        this.user = user;
        setOpaque(false);
        setLayout(new BorderLayout());

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new RtlBoxLayout(top, BoxLayout.Y_AXIS));
        top.add(label(I18n.t("Vérifiez votre rendez-vous"), Theme.font(Font.BOLD, 20), Theme.DARK));
        top.add(Box.createVerticalStrut(4));
        top.add(label(I18n.t("Si tout est correct, cliquez sur « Confirmer le rendez-vous »."), Theme.BODY, Theme.MUTED));
        top.add(Box.createVerticalStrut(20));

        RoundedPanel summary = new RoundedPanel(14, Theme.CREAM, Theme.BORDER);
        summary.setLayout(new GridBagLayout());
        summary.setBorder(BorderFactory.createEmptyBorder(22, 24, 8, 24));
        summary.setAlignmentX(Component.LEFT_ALIGNMENT);
        for (int i = 0; i < LABELS().length; i++) {
            GridBagConstraints g = new GridBagConstraints();
            g.gridx = 0;
            g.gridy = i;
            g.anchor = GridBagConstraints.FIRST_LINE_START;
            g.insets = new Insets(0, 0, 14, 28);
            JLabel l = new JLabel(LABELS()[i]);
            l.setFont(Theme.font(Font.PLAIN, 13));
            l.setForeground(Theme.MUTED);
            summary.add(l, g);

            g = new GridBagConstraints();
            g.gridx = 1;
            g.gridy = i;
            g.weightx = 1;
            g.fill = GridBagConstraints.HORIZONTAL;
            g.anchor = GridBagConstraints.FIRST_LINE_START;
            g.insets = new Insets(0, 0, 14, 0);
            values[i] = value();
            if (i == 0) {                                  // the service row starts with its icon
                JPanel withIcon = new JPanel(new BorderLayout(8, 0));
                withIcon.setOpaque(false);
                serviceIcon.setVerticalAlignment(JLabel.TOP);
                withIcon.add(serviceIcon, BorderLayout.LINE_START);
                withIcon.add(values[i], BorderLayout.CENTER);
                summary.add(withIcon, g);
            } else {
                summary.add(values[i], g);
            }
        }
        top.add(summary);
        top.add(Box.createVerticalStrut(14));

        RoundedPanel note = new RoundedPanel(12, Theme.PEACH, Theme.WARM_BORDER);
        note.setLayout(new BorderLayout());
        note.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        note.setAlignmentX(Component.LEFT_ALIGNMENT);
        noteText.setFont(Theme.font(Font.PLAIN, 13));
        noteText.setForeground(Theme.PRIMARY_TEXT);
        note.add(noteText, BorderLayout.CENTER);
        top.add(note);
        top.add(Box.createVerticalStrut(12));

        // the service's "what to bring" text, when it has one
        instructionsBox.setLayout(new BorderLayout(0, 6));
        instructionsBox.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        instructionsBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        instructionsBox.add(label(I18n.t("À prévoir pour ce rendez-vous"), Theme.font(Font.BOLD, 13), Theme.DARK), BorderLayout.NORTH);
        instructionsText.setFont(Theme.font(Font.PLAIN, 13));
        instructionsBox.add(instructionsText, BorderLayout.CENTER);
        instructionsBox.setVisible(false);
        top.add(instructionsBox);
        add(top, BorderLayout.NORTH);
    }

    /** Called each time the student arrives on this step. */
    public void refresh() {
        if (state.service == null || state.date == null || state.time == null) return;
        String date = state.date.format(DATE());
        values[0].setText(I18n.data(state.service.name()));
        serviceIcon.setIcon(ServiceIcon.of(state.service, 18, null));
        values[1].setText(Character.toUpperCase(date.charAt(0)) + date.substring(1));
        values[2].setText(state.time.format(TIME) + " – "
                + state.time.plusMinutes(state.service.durationMin()).format(TIME));
        values[3].setText(I18n.data(state.service.location()));
        values[4].setText(state.reason);
        values[5].setText(state.notes == null || state.notes.isBlank() ? "—" : state.notes);
        values[6].setText(user.fullName());
        showRules(null);
        int serviceId = state.service.id();
        new javax.swing.SwingWorker<model.ServiceRules, Void>() {
            @Override protected model.ServiceRules doInBackground() throws Exception { return new dao.ServiceSettingsDao().rules(serviceId); }
            @Override protected void done() {
                try {
                    if (state.service != null && state.service.id() == serviceId) showRules(get());
                } catch (Exception ignored) {
                    // the summary stays without instructions
                }
            }
        }.execute();
    }

    private void showRules(model.ServiceRules r) {
        autoConfirm = r != null && r.autoConfirm();
        noteText.setText(autoConfirm
                ? I18n.t("Ce service confirme les rendez-vous automatiquement : il sera confirmé dès que vous cliquez.")
                : I18n.t("Votre demande sera envoyée au service. Elle restera « En attente » ")
                  + I18n.t("jusqu'à sa confirmation par le responsable."));
        boolean show = r != null && r.hasInstructions();
        instructionsText.setText(show ? r.instructions().strip() : "");
        instructionsBox.setVisible(show);
        revalidate();
    }

    private static JTextArea value() {
        JTextArea t = new JTextArea();
        t.setEditable(false);
        ((javax.swing.text.DefaultCaret) t.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);   // read-only: setting the text must not scroll the page
        t.setFocusable(false);
        t.setOpaque(false);
        t.setLineWrap(true);
        t.setWrapStyleWord(true);
        t.setBorder(null);
        t.setFont(Theme.font(Font.BOLD, 14));
        t.setForeground(Theme.DARK);
        return t;
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}