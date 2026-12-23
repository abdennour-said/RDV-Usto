package ui.student;

import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.UserDao;
import model.StudentProfile;
import model.User;
import ui.common.RoundedPanel;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.util.ArrayList;
import java.util.List;

public class InfoStep extends JPanel {

    private final BookingState state;
    private final User user;
    private final ReasonTiles reason;
    private static final int MAX_NOTES = 500;
    private final JTextArea notes = new JTextArea(3, 20);
    private final JLabel identity = label(I18n.t("Chargement…"), Theme.font(Font.BOLD, 14), Theme.DARK);
    private boolean filling;
    private boolean profileLoaded;
    private String filledFor = "";
    /** False until the first visit: a booking kept from earlier keeps its motif and message. */
    private boolean shown;

    public InfoStep(BookingState state, User user, Runnable onChange) {
        this.state = state;
        this.user = user;
        this.reason = new ReasonTiles(r -> {
            if (filling) return;
            state.reason = r;
            onChange.run();
        });
        setOpaque(false);
        setLayout(new BorderLayout());

        JPanel col = new JPanel();
        col.setOpaque(false);
        col.setLayout(new RtlBoxLayout(col, BoxLayout.Y_AXIS));

        col.add(label(I18n.t("Détails de votre demande"), Theme.font(Font.BOLD, 20), Theme.DARK));
        col.add(Box.createVerticalStrut(4));
        col.add(label(I18n.t("Indiquez l'objet de votre rendez-vous."), Theme.BODY, Theme.MUTED));
        col.add(Box.createVerticalStrut(18));

        // Identity banner: read from the account, never typed again
        RoundedPanel banner = new RoundedPanel(14, Theme.CREAM, Theme.BORDER);
        banner.setLayout(new RtlBoxLayout(banner, BoxLayout.Y_AXIS));
        banner.setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));
        banner.setAlignmentX(Component.LEFT_ALIGNMENT);
        banner.setPreferredSize(new Dimension(100, 70));
        banner.setMaximumSize(new Dimension(Integer.MAX_VALUE, 70));
        banner.add(identity);
        banner.add(Box.createVerticalStrut(2));
        banner.add(label(I18n.t("Ces informations viennent de votre compte."), Theme.font(Font.PLAIN, 12), Theme.MUTED));
        col.add(banner);
        col.add(Box.createVerticalStrut(22));

        col.add(label(I18n.t("Motif du rendez-vous *"), Theme.font(Font.BOLD, 14), Theme.DARK));
        col.add(Box.createVerticalStrut(2));
        col.add(label(I18n.t("Choisissez ce qui correspond le mieux à votre demande."), Theme.font(Font.PLAIN, 12), Theme.MUTED));
        col.add(Box.createVerticalStrut(10));
        col.add(reason);
        col.add(Box.createVerticalStrut(18));

        JPanel msgHead = new JPanel(new BorderLayout());
        msgHead.setOpaque(false);
        msgHead.setAlignmentX(Component.LEFT_ALIGNMENT);
        msgHead.add(label(I18n.t("Message pour le service (facultatif)"), Theme.font(Font.BOLD, 14), Theme.DARK), BorderLayout.LINE_START);
        JLabel counter = label("0 / " + MAX_NOTES, Theme.font(Font.PLAIN, 12), Theme.MUTED);
        msgHead.add(counter, BorderLayout.LINE_END);
        msgHead.setMaximumSize(new Dimension(Integer.MAX_VALUE, msgHead.getPreferredSize().height));
        col.add(msgHead);
        col.add(Box.createVerticalStrut(2));
        col.add(label(I18n.t("Une précision utile au service : un numéro de dossier, un document que vous apporterez…"), Theme.font(Font.PLAIN, 12), Theme.MUTED));
        col.add(Box.createVerticalStrut(8));
        notes.setLineWrap(true);
        notes.getAccessibleContext().setAccessibleName(I18n.t("Précisions pour le service (facultatif)"));
        notes.setWrapStyleWord(true);
        notes.setFont(Theme.BODY);
        notes.setOpaque(false);
        notes.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        notes.putClientProperty("JTextField.placeholderText", I18n.t("Ex. Mon dossier n° 2024-118 ; j'apporterai l'original du relevé."));
        ((javax.swing.text.AbstractDocument) notes.getDocument()).setDocumentFilter(new javax.swing.text.DocumentFilter() {
            @Override public void insertString(FilterBypass fb, int off, String str, javax.swing.text.AttributeSet at) throws javax.swing.text.BadLocationException {
                replace(fb, off, 0, str, at);
            }
            @Override public void replace(FilterBypass fb, int off, int len, String str, javax.swing.text.AttributeSet at) throws javax.swing.text.BadLocationException {
                int room = MAX_NOTES - (fb.getDocument().getLength() - len);
                if (str != null && str.length() > room) str = str.substring(0, Math.max(0, room));
                super.replace(fb, off, len, str, at);
            }
        });
        notes.getDocument().addDocumentListener(new DocumentListener() {
            private void sync() {
                state.notes = notes.getText().trim();
                counter.setText(notes.getDocument().getLength() + " / " + MAX_NOTES);
            }
            @Override public void insertUpdate(DocumentEvent e)  { sync(); }
            @Override public void removeUpdate(DocumentEvent e)  { sync(); }
            @Override public void changedUpdate(DocumentEvent e) { sync(); }
        });
        RoundedPanel field = new RoundedPanel(12, Theme.CREAM, Theme.BORDER);
        field.setLayout(new BorderLayout());
        field.setBorder(BorderFactory.createEmptyBorder(1, 1, 1, 1));          // room for the rounded frame
        JScrollPane scroll = new JScrollPane(notes, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setBorder(null);
        field.add(scroll);
        notes.addFocusListener(new java.awt.event.FocusAdapter() {             // the frame turns to the accent while typing
            @Override public void focusGained(java.awt.event.FocusEvent e) { field.setBorderColor(Theme.ACCENT); }
            @Override public void focusLost(java.awt.event.FocusEvent e) { field.setBorderColor(Theme.BORDER); }
        });
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setPreferredSize(new Dimension(100, 120));
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 120));
        col.add(field);

        add(col, BorderLayout.NORTH);
    }

    /** Called each time the student arrives on this step. */
    public void refresh() {
        String name = state.service == null ? "" : state.service.name();   // the French name: the same in every language
        if (!shown) {                                          // first visit (maybe of a booking kept from earlier)
            shown = true;
            filledFor = name;
            if (notes.getText().isEmpty() && !state.notes.isEmpty()) notes.setText(state.notes);
        }
        if (!name.equals(filledFor)) {
            filledFor = name;
            state.reason = "";                                 // a new service means a new list of motifs
        }
        filling = true;
        reason.setReasons(java.util.Arrays.asList(reasonsFor(name)), state.reason);
        filling = false;
        loadProfile();
    }

    private void loadProfile() {
        if (profileLoaded) return;
        new SwingWorker<StudentProfile, Void>() {
            @Override protected StudentProfile doInBackground() throws Exception {
                return new UserDao().profile(user.id());
            }
            @Override protected void done() {
                try {
                    StudentProfile p = get();
                    if (p == null) {
                        identity.setText(user.fullName());
                        return;
                    }
                    List<String> parts = new ArrayList<>();
                    parts.add(p.fullName());
                    if (notBlank(p.studentNumber())) parts.add(I18n.t("Matricule ") + p.studentNumber());
                    if (notBlank(p.faculty())) parts.add(I18n.data(p.faculty()));
                    if (notBlank(p.studyLevel())) parts.add(I18n.data(p.studyLevel()));
                    identity.setText(String.join("  ·  ", parts));
                    profileLoaded = true;
                } catch (Exception ex) {
                    ex.printStackTrace();
                    identity.setText(user.fullName());
                }
            }
        }.execute();
    }

    private static boolean notBlank(String s) { return s != null && !s.isBlank(); }

    /**
     * The usual motifs of a service, in French (the tiles translate them). Found from the service's French
     * name, so a department's own office ("Scolarité – Génie civil", "Bureau des examens – …") gets the
     * motifs of its kind; any other service gets general motifs. "Autre demande" always comes last.
     */
    public static String[] reasonsFor(String serviceName) {
        String n = serviceName == null ? "" : serviceName.strip();
        if (n.startsWith("Scolarité")) return new String[]{"Attestation de scolarité", "Relevé de notes", "Réinscription",
                                             "Suivi de dossier", "Retrait de diplôme", "Autre demande"};
        if (n.startsWith("Orientation")) return new String[]{"Réorientation", "Projet professionnel",
                                             "Choix de master", "Recherche de stage", "Autre demande"};
        if (n.startsWith("Vie étudiante")) return new String[]{"Demande de bourse", "Hébergement",
                                             "Associations étudiantes", "Aide sociale", "Autre demande"};
        if (n.startsWith("Relations internationales")) return new String[]{"Programme Erasmus+", "Mobilité internationale",
                                             "Documents de départ", "Autre demande"};
        if (n.startsWith("Stages")) return new String[]{"Convention de stage", "Sujet de PFE", "Encadrement du PFE",
                                             "Soutenance", "Attestation de stage", "Autre demande"};
        if (n.startsWith("Bureau des examens")) return new String[]{"Consultation de copie", "Réclamation de note",
                                             "Examen de rattrapage", "Absence justifiée", "Calendrier des examens", "Autre demande"};
        if (n.startsWith("Laboratoire")) return new String[]{"Accès au laboratoire", "Réservation d'un poste",
                                             "Compte informatique", "Installation d'un logiciel", "Autre demande"};
        return new String[]{"Demande d'information", "Dépôt de document", "Suivi de dossier", "Autre demande"};
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}