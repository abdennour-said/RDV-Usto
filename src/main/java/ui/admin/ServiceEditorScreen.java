package ui.admin;

import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.AdminDao;
import dao.AuditDao;
import dao.TranslationDao;
import model.Service;
import model.Translations;
import model.User;
import ui.common.Buttons;
import ui.common.FitPanel;
import ui.common.RoundedPanel;
import ui.common.ServiceIcon;
import ui.common.Theme;
import ui.student.ServiceCard;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.sql.SQLException;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Administrator page "Nouveau service" / "Modifier le service": the form on the left in four short
 * sections (Identité with an icon picker, Rendez-vous, Description, Visibilité) and, on the right,
 * a live preview of the exact card students will see. Used for creating ({@code service} null) and editing.
 */
public class ServiceEditorScreen extends JPanel {
    private static final String DEFAULT_LOCATION = "USTO-MB · Bir El Djir, Oran";
    private static final int MAX_DESCRIPTION = 200;
    private static final int[] DURATIONS = {15, 20, 30, 45, 60};

    private final User admin;
    private final Service editing;                       // null while creating
    private final Runnable onCancel;
    private final Consumer<String> onSaved;              // receives the confirmation message
    private final AdminDao adminDao = new AdminDao();
    private final AuditDao auditDao = new AuditDao();

    private final JTextField nameField = new JTextField();
    private final JTextField locationField = new JTextField();
    private final JTextArea descriptionArea = new JTextArea(4, 20);
    private final TranslationFields translations = new TranslationFields(true);
    private final JLabel counter = new JLabel(" ");
    private final JSpinner durationSpinner = new JSpinner(new SpinnerNumberModel(30, 5, 240, 5));
    private final Map<ServiceIcon.Kind, JToggleButton> iconButtons = new EnumMap<>(ServiceIcon.Kind.class);
    private final JToggleButton autoIcon = new IconChoice(null);
    private final JLabel autoHint = new JLabel(" ");
    private final JToggleButton[] durationChips = new JToggleButton[DURATIONS.length];
    private final JToggleButton activeChoice = new Segment(I18n.t("Actif"), I18n.t("visible par les étudiants"));
    private final JToggleButton inactiveChoice = new Segment(I18n.t("Inactif"), I18n.t("masqué aux étudiants"));
    private final JPanel previewHolder = new JPanel(new BorderLayout());
    private final JLabel previewNote = new JLabel(" ");
    private final JLabel error = new JLabel(" ");
    private final JButton save;
    private boolean syncing;                             // avoids loops between chips and spinner

    public ServiceEditorScreen(User admin, Service service, Runnable onCancel, Consumer<String> onSaved) {
        this.admin = admin;
        this.editing = service;
        this.onCancel = onCancel;
        this.onSaved = onSaved;
        this.save = Buttons.primary(service == null ? I18n.t("Créer le service") : I18n.t("Enregistrer les modifications"));
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        add(header());
        add(Box.createVerticalStrut(24));

        JPanel body = new FitPanel(new GridBagLayout());
        body.setAlignmentX(Component.LEFT_ALIGNMENT);
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.weightx = 0.6;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.NORTH;
        g.insets = new Insets(0, 0, 0, 24);
        body.add(column(form(), 62), g);                 // small widths: the weights decide the split
        g = new GridBagConstraints();
        g.gridx = 1;
        g.weightx = 0.4;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.NORTH;
        body.add(column(previewColumn(), 38), g);
        add(body);
        add(Box.createVerticalGlue());

        fill();
        updatePreview();
        SwingUtilities.invokeLater(nameField::requestFocusInWindow);
    }

    /**
     * Wraps a column so GridBagLayout splits the width by the weights (a small preferred width) while
     * the height always follows the content (the preview card changes height as you type).
     */
    private static JComponent column(JComponent content, int width) {
        JPanel p = new JPanel(new BorderLayout()) {
            @Override public Dimension getPreferredSize() {
                return new Dimension(width, content.getPreferredSize().height);
            }
        };
        p.setOpaque(false);
        p.add(content, BorderLayout.CENTER);
        return p;
    }

    // =====================================================================
    // Header
    // =====================================================================
    private JPanel header() {
        JPanel row = new FitPanel(new BorderLayout());
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new RtlBoxLayout(titles, BoxLayout.Y_AXIS));
        titles.add(label(editing == null ? I18n.t("Nouveau service") : I18n.t("Modifier le service"), Theme.font(Font.BOLD, 28), Theme.DARK));
        titles.add(Box.createVerticalStrut(2));
        titles.add(label(I18n.t("Administration / Services / ") + (editing == null ? I18n.t("Nouveau service") : editing.name()),
                Theme.font(Font.PLAIN, 12), Theme.MUTED));
        titles.add(Box.createVerticalStrut(10));
        titles.add(label(editing == null
                        ? I18n.t("Décrivez le service tel que les étudiants le verront, puis créez-le.")
                        : I18n.t("Les changements sont visibles par les étudiants dès l'enregistrement."),
                Theme.font(Font.PLAIN, 15), Theme.DARK));
        row.add(titles, BorderLayout.LINE_START);
        JButton back = Buttons.secondary(I18n.t("‹  Retour aux services"));
        back.setPreferredSize(new Dimension(back.getPreferredSize().width, 42));
        back.addActionListener(e -> onCancel.run());
        JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        right.setOpaque(false);
        right.add(back);
        row.add(right, BorderLayout.LINE_END);
        return row;
    }

    // =====================================================================
    // Form
    // =====================================================================
    private JComponent form() {
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new RtlBoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(24, 28, 24, 28));

        // ---- Identité
        card.add(section("1", I18n.t("Identité")));
        card.add(Box.createVerticalStrut(12));
        style(nameField, I18n.t("Ex. Bibliothèque universitaire"));
        card.add(field(I18n.t("Nom du service *"), nameField));
        card.add(Box.createVerticalStrut(14));
        card.add(label(I18n.t("Icône"), Theme.font(Font.BOLD, 13), Theme.DARK));
        card.add(Box.createVerticalStrut(8));
        JPanel icons = new JPanel(new GridLayout(2, 6, 8, 8));
        icons.setOpaque(false);
        icons.setAlignmentX(Component.LEFT_ALIGNMENT);
        ButtonGroup iconGroup = new ButtonGroup();
        iconGroup.add(autoIcon);
        icons.add(autoIcon);
        autoIcon.addActionListener(e -> updatePreview());
        for (ServiceIcon.Kind k : ServiceIcon.Kind.values()) {
            JToggleButton b = new IconChoice(k);
            b.addActionListener(e -> updatePreview());
            iconGroup.add(b);
            iconButtons.put(k, b);
            icons.add(b);
        }
        icons.setMaximumSize(new Dimension(6 * 64 + 5 * 8, 2 * 56 + 8));
        card.add(icons);
        card.add(Box.createVerticalStrut(6));
        autoHint.setFont(Theme.font(Font.PLAIN, 12));
        autoHint.setForeground(Theme.MUTED);
        autoHint.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(autoHint);
        card.add(Box.createVerticalStrut(22));

        // ---- Rendez-vous
        card.add(section("2", I18n.t("Rendez-vous")));
        card.add(Box.createVerticalStrut(12));
        card.add(label(I18n.t("Durée d'un rendez-vous *"), Theme.font(Font.BOLD, 13), Theme.DARK));
        card.add(Box.createVerticalStrut(8));
        JPanel durations = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        durations.setOpaque(false);
        durations.setAlignmentX(Component.LEFT_ALIGNMENT);
        ButtonGroup durationGroup = new ButtonGroup();
        for (int i = 0; i < DURATIONS.length; i++) {
            final int minutes = DURATIONS[i];
            JToggleButton chip = new Chip(minutes + I18n.t(" min"));
            chip.addActionListener(e -> {
                syncing = true;
                durationSpinner.setValue(minutes);
                syncing = false;
                updatePreview();
            });
            durationGroup.add(chip);
            durationChips[i] = chip;
            durations.add(chip);
            durations.add(Box.createHorizontalStrut(8));
        }
        durations.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        card.add(durations);
        card.add(Box.createVerticalStrut(10));
        // a custom duration on its own line (next to the chips it did not fit and was hidden)
        JPanel custom = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        custom.setOpaque(false);
        custom.setAlignmentX(Component.LEFT_ALIGNMENT);
        custom.add(label(I18n.t("Autre durée :"), Theme.font(Font.PLAIN, 13), Theme.MUTED));
        custom.add(Box.createHorizontalStrut(10));
        durationSpinner.setFont(Theme.BODY);
        durationSpinner.setPreferredSize(new Dimension(90, 38));
        durationSpinner.getAccessibleContext().setAccessibleName(I18n.t("Durée en minutes"));
        durationSpinner.addChangeListener(e -> {
            if (syncing) return;
            int v = (Integer) durationSpinner.getValue();
            durationGroup.clearSelection();
            for (int i = 0; i < DURATIONS.length; i++) if (DURATIONS[i] == v) durationChips[i].setSelected(true);
            updatePreview();
        });
        custom.add(durationSpinner);
        custom.add(Box.createHorizontalStrut(8));
        custom.add(label(I18n.t("min (de 5 à 240)"), Theme.font(Font.PLAIN, 13), Theme.MUTED));
        custom.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        card.add(custom);
        card.add(Box.createVerticalStrut(14));
        style(locationField, DEFAULT_LOCATION);
        card.add(field(I18n.t("Lieu"), locationField));
        card.add(Box.createVerticalStrut(22));

        // ---- Description
        card.add(section("3", I18n.t("Description")));
        card.add(Box.createVerticalStrut(12));
        descriptionArea.setLineWrap(true);
        descriptionArea.setWrapStyleWord(true);
        descriptionArea.setFont(Theme.BODY);
        descriptionArea.setForeground(Theme.DARK);
        descriptionArea.setBackground(Theme.CREAM);
        descriptionArea.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        descriptionArea.getAccessibleContext().setAccessibleName(I18n.t("Description du service"));
        RoundedPanel area = new RoundedPanel(12, Theme.CREAM, Theme.BORDER);
        area.setLayout(new BorderLayout());
        area.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        area.add(descriptionArea, BorderLayout.CENTER);
        area.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(area);
        card.add(Box.createVerticalStrut(6));
        JPanel countRow = new FitPanel(new BorderLayout());
        countRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        countRow.add(label(I18n.t("Une phrase qui dit à l'étudiant quand venir à ce service."), Theme.font(Font.PLAIN, 12), Theme.MUTED),
                BorderLayout.LINE_START);
        counter.setFont(Theme.font(Font.PLAIN, 12));
        countRow.add(counter, BorderLayout.LINE_END);
        card.add(countRow);
        card.add(Box.createVerticalStrut(22));

        // ---- Traductions (Arabic / English names shown to students using the app in those languages)
        card.add(section("4", I18n.t("Traductions (facultatif)")));
        card.add(Box.createVerticalStrut(12));
        card.add(translations);
        card.add(Box.createVerticalStrut(22));

        // ---- Visibilité
        card.add(section("5", I18n.t("Visibilité")));
        card.add(Box.createVerticalStrut(12));
        JPanel status = new JPanel(new GridLayout(1, 2, 10, 0));
        status.setOpaque(false);
        status.setAlignmentX(Component.LEFT_ALIGNMENT);
        ButtonGroup statusGroup = new ButtonGroup();
        statusGroup.add(activeChoice);
        statusGroup.add(inactiveChoice);
        activeChoice.addActionListener(e -> updatePreview());
        inactiveChoice.addActionListener(e -> updatePreview());
        status.add(activeChoice);
        status.add(inactiveChoice);
        status.setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
        card.add(status);
        card.add(Box.createVerticalStrut(18));

        // ---- footer
        error.setFont(Theme.font(Font.PLAIN, 13));
        error.setForeground(Theme.ERROR);
        error.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(error);
        card.add(Box.createVerticalStrut(8));
        JButton cancel = Buttons.secondary(I18n.t("Annuler"));
        for (JButton b : new JButton[]{cancel, save}) b.setPreferredSize(new Dimension(b.getPreferredSize().width, 44));
        cancel.addActionListener(e -> onCancel.run());
        save.addActionListener(e -> save());
        JPanel buttons = new FitPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        buttons.add(cancel);
        buttons.add(save);
        card.add(buttons);

        DocumentListener live = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { updatePreview(); }
            @Override public void removeUpdate(DocumentEvent e) { updatePreview(); }
            @Override public void changedUpdate(DocumentEvent e) { updatePreview(); }
        };
        nameField.getDocument().addDocumentListener(live);
        locationField.getDocument().addDocumentListener(live);
        descriptionArea.getDocument().addDocumentListener(live);
        return card;
    }

    // =====================================================================
    // Live preview
    // =====================================================================
    private JComponent previewColumn() {
        JPanel col = new JPanel();
        col.setOpaque(false);
        col.setLayout(new RtlBoxLayout(col, BoxLayout.Y_AXIS));
        col.add(label(I18n.t("Aperçu côté étudiant"), Theme.font(Font.BOLD, 16), Theme.DARK));
        col.add(Box.createVerticalStrut(4));
        col.add(label(I18n.t("<html>La carte que les étudiants verront à l'étape<br>« Choisir un service ».</html>"),
                Theme.font(Font.PLAIN, 13), Theme.MUTED));
        col.add(Box.createVerticalStrut(14));
        previewHolder.setOpaque(false);
        previewHolder.setAlignmentX(Component.LEFT_ALIGNMENT);
        col.add(previewHolder);
        col.add(Box.createVerticalStrut(12));
        previewNote.setFont(Theme.font(Font.PLAIN, 13));
        previewNote.setAlignmentX(Component.LEFT_ALIGNMENT);
        col.add(previewNote);
        return col;
    }

    /** Rebuilds the student card from what is typed now. */
    private void updatePreview() {
        String name = nameField.getText().trim();
        String description = descriptionArea.getText().trim();
        String location = locationField.getText().trim();
        ServiceIcon.Kind chosen = chosenIcon();
        Service draft = new Service(editing == null ? -1 : editing.id(),
                name.isEmpty() ? I18n.t("Nom du service") : name,
                description.isEmpty() ? I18n.t("La description apparaîtra ici.") : description,
                (Integer) durationSpinner.getValue(),
                location.isEmpty() ? DEFAULT_LOCATION : location,
                activeChoice.isSelected(), chosen == null ? null : chosen.name());
        previewHolder.removeAll();
        ServiceCard card = new ServiceCard(draft, () -> {});
        card.setFocusable(false);
        previewHolder.add(card, BorderLayout.CENTER);
        previewHolder.revalidate();
        previewHolder.repaint();

        ServiceIcon.Kind guessed = ServiceIcon.kindOf(name);
        autoHint.setText(I18n.t("Automatique : choisie d'après le nom") + (name.isEmpty() ? "." : I18n.t(" (ici : ") + guessed.label() + ")."));
        for (Map.Entry<ServiceIcon.Kind, JToggleButton> e : iconButtons.entrySet()) e.getValue().repaint();
        autoIcon.repaint();

        int n = descriptionArea.getText().length();
        counter.setText(n + " / " + MAX_DESCRIPTION);
        counter.setForeground(n > MAX_DESCRIPTION ? Theme.ERROR : Theme.MUTED);

        if (inactiveChoice.isSelected()) {
            previewNote.setText(I18n.t("Service inactif : les étudiants ne voient pas cette carte."));
            previewNote.setForeground(Theme.ERROR);
        } else {
            previewNote.setText(I18n.t("Service actif : proposé aux étudiants."));
            previewNote.setForeground(Theme.SUCCESS);
        }
    }

    private ServiceIcon.Kind chosenIcon() {
        for (Map.Entry<ServiceIcon.Kind, JToggleButton> e : iconButtons.entrySet()) {
            if (e.getValue().isSelected()) return e.getKey();
        }
        return null;                                      // Automatique
    }

    // =====================================================================
    // Load and save
    // =====================================================================
    private void fill() {
        Service s = editing;
        nameField.setText(s == null ? "" : s.name());
        descriptionArea.setText(s == null || s.description() == null ? "" : s.description());
        locationField.setText(s == null || s.location() == null ? "" : s.location());
        durationSpinner.setValue(s == null ? 30 : Math.max(5, Math.min(240, s.durationMin())));
        ServiceIcon.Kind chosen = s == null ? null : ServiceIcon.parse(s.icon());
        if (chosen == null) autoIcon.setSelected(true); else iconButtons.get(chosen).setSelected(true);
        (s == null || s.active() ? activeChoice : inactiveChoice).setSelected(true);
        if (s != null) {
            new SwingWorker<Translations, Void>() {
                @Override protected Translations doInBackground() throws Exception { return new TranslationDao().forService(s.id()); }
                @Override protected void done() {
                    try {
                        translations.set(get());
                    } catch (Exception ex) {
                        System.err.println("Translations not loaded: " + ex.getMessage());   // the fields stay empty
                    }
                }
            }.execute();
        }
    }

    private void save() {
        String name = nameField.getText().trim();
        String description = descriptionArea.getText().trim();
        String location = locationField.getText().trim();
        int duration = (Integer) durationSpinner.getValue();
        boolean active = activeChoice.isSelected();
        ServiceIcon.Kind chosen = chosenIcon();

        String problem = null;
        if (name.length() < 2) problem = I18n.t("Saisissez le nom du service (2 caractères minimum).");
        else if (name.length() > 80) problem = I18n.t("Le nom est trop long (80 caractères maximum).");
        else if (description.length() > MAX_DESCRIPTION) problem = I18n.t("La description est trop longue (") + MAX_DESCRIPTION + I18n.t(" caractères maximum).");
        else if (location.length() > 120) problem = I18n.t("Le lieu est trop long (120 caractères maximum).");
        else problem = translations.problem();
        if (problem != null) {
            error.setText(problem);
            return;
        }
        final String finalLocation = location.isEmpty() ? DEFAULT_LOCATION : location;
        final String finalDescription = description.isEmpty() ? null : description;
        final String icon = chosen == null ? null : chosen.name();
        final Service target = editing;
        final Translations typed = translations.get();

        error.setText(" ");
        save.setEnabled(false);
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws Exception {
                int exceptId = target == null ? -1 : target.id();
                if (adminDao.serviceNameTaken(name, exceptId)) return I18n.t("Un service porte déjà ce nom.");
                String action;
                if (target == null) {
                    adminDao.createService(name, finalDescription, duration, finalLocation, active, icon);
                    action = I18n.t("Service créé : ") + name;
                } else {
                    adminDao.updateService(target.id(), name, finalDescription, duration, finalLocation, active, icon);
                    if (target.active() && !active) action = I18n.t("Service désactivé : ") + name;
                    else if (!target.active() && active) action = I18n.t("Service réactivé : ") + name;
                    else action = I18n.t("Service modifié : ") + name;
                }
                try {
                    new TranslationDao().saveService(name, typed);
                    I18n.reloadDataTexts();                     // every screen shows the new names at once
                } catch (SQLException ex) {
                    System.err.println("Translations not saved (run database/translations.sql): " + ex.getMessage());
                }
                // every screen shows the new icon at once (the new service's id is known after the next load)
                for (Service s : adminDao.allServices()) ServiceIcon.remember(s);
                try {
                    auditDao.log(admin.id(), action);
                } catch (SQLException ignored) {
                    // the audit table is optional; the service was saved anyway
                }
                return null;
            }
            @Override protected void done() {
                save.setEnabled(true);
                try {
                    String problem = get();
                    if (problem != null) {
                        error.setText(problem);
                        return;
                    }
                    onSaved.accept(target == null
                            ? I18n.t("Service « ") + name + I18n.t(" » créé. Affectez-lui un responsable et ouvrez des disponibilités.")
                            : I18n.t("Service « ") + name + I18n.t(" » enregistré."));
                } catch (Exception ex) {
                    ex.printStackTrace();
                    error.setText(I18n.t("L'enregistrement a échoué. Vérifiez la connexion à la base de données."));
                }
            }
        }.execute();
    }

    // =====================================================================
    // Small parts
    // =====================================================================
    /** "1  Identité": a numbered section title with a thin rule. */
    private static JComponent section(String number, String title) {
        JPanel p = new FitPanel(new BorderLayout(10, 0));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        JComponent badge = new JComponent() {
            { setPreferredSize(new Dimension(24, 24)); }
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setColor(Theme.PEACH);
                g2.fillOval(0, 0, 24, 24);
                g2.setColor(Theme.PRIMARY);
                g2.setFont(Theme.font(Font.BOLD, 12));
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(number, (24 - fm.stringWidth(number)) / 2, Theme.baseline(fm, 24));
                g2.dispose();
            }
        };
        p.add(badge, BorderLayout.LINE_START);
        p.add(label(title, Theme.font(Font.BOLD, 17), Theme.DARK), BorderLayout.CENTER);
        return p;
    }

    private static JPanel field(String title, JComponent input) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(label(title, Theme.font(Font.BOLD, 13), Theme.DARK));
        p.add(Box.createVerticalStrut(6));
        input.setAlignmentX(Component.LEFT_ALIGNMENT);
        input.setPreferredSize(new Dimension(100, 42));
        input.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        input.getAccessibleContext().setAccessibleName(title.replace(" *", ""));
        p.add(input);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
        return p;
    }

    private static void style(JTextField f, String placeholder) {
        f.putClientProperty("JTextField.placeholderText", placeholder);
        f.putClientProperty("JTextField.padding", new Insets(0, 14, 0, 14));
        f.setFont(Theme.BODY);
        f.setBackground(Theme.CREAM);
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /** Base for the hand-painted toggles below: hover, focus ring, repaint on every change. */
    private abstract static class Toggle extends JToggleButton {
        Toggle() {
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getModel().addChangeListener(e -> repaint());
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
        }

        /** Rounded box: primary when selected, accent tint on hover, ring when focused. */
        void paintBox(Graphics2D g2, int arc) {
            int w = getWidth(), h = getHeight();
            boolean on = isSelected();
            g2.setColor(on ? Theme.PEACH : getModel().isRollover() ? Theme.HOVER : Theme.SURFACE);
            g2.fillRoundRect(0, 0, w - 1, h - 1, arc, arc);
            g2.setColor(isFocusOwner() ? Theme.ACCENT : on ? Theme.PRIMARY : Theme.BORDER);
            g2.setStroke(new BasicStroke(on || isFocusOwner() ? 2f : 1f));
            g2.drawRoundRect(1, 1, w - 3, h - 3, arc, arc);
        }

        static Graphics2D smooth(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            return g2;
        }
    }

    /** One square of the icon picker; {@code kind} null = "Auto". */
    private static final class IconChoice extends Toggle {
        private final ServiceIcon.Kind kind;

        IconChoice(ServiceIcon.Kind kind) {
            this.kind = kind;
            setPreferredSize(new Dimension(64, 56));
            String name = kind == null ? I18n.t("Automatique") : kind.label();
            setToolTipText(name);
            getAccessibleContext().setAccessibleName(I18n.t("Icône ") + name);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g);
            paintBox(g2, 12);
            Color ink = isSelected() ? Theme.PRIMARY_TEXT : Theme.MUTED;
            if (kind == null) {
                g2.setColor(ink);
                g2.setFont(Theme.font(Font.BOLD, 12));
                FontMetrics fm = g2.getFontMetrics();
                g2.drawString(I18n.t("Auto"), (getWidth() - fm.stringWidth(I18n.t("Auto"))) / 2, Theme.baseline(fm, getHeight()));
            } else {
                new ServiceIcon(kind, 26, ink).paintIcon(this, g2, (getWidth() - 26) / 2, (getHeight() - 26) / 2);
            }
            g2.dispose();
        }
    }

    /** "15 min" chip of the duration row. */
    private static final class Chip extends Toggle {
        private final String text;

        Chip(String text) {
            this.text = text;
            setPreferredSize(new Dimension(74, 38));
            getAccessibleContext().setAccessibleName(I18n.t("Durée ") + text);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g);
            paintBox(g2, 38);
            g2.setFont(Theme.font(isSelected() ? Font.BOLD : Font.PLAIN, 13));
            g2.setColor(isSelected() ? Theme.PRIMARY_TEXT : Theme.DARK);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(text, (getWidth() - fm.stringWidth(text)) / 2, Theme.baseline(fm, getHeight()));
            g2.dispose();
        }
    }

    /** "Actif — visible par les étudiants": a two-line choice with a radio dot. */
    private static final class Segment extends Toggle {
        private final String title, hint;

        Segment(String title, String hint) {
            this.title = title;
            this.hint = hint;
            setPreferredSize(new Dimension(150, 56));
            getAccessibleContext().setAccessibleName(title + ", " + hint);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = smooth(g);
            paintBox(g2, 12);
            int cy = getHeight() / 2, w = getWidth();
            boolean rtl = !getComponentOrientation().isLeftToRight();   // Arabic: radio on the right
            int rx = rtl ? w - 14 - 16 : 14;
            g2.setColor(isSelected() ? Theme.PRIMARY : Theme.BORDER);
            g2.setStroke(new BasicStroke(2f));
            g2.drawOval(rx, cy - 8, 16, 16);
            if (isSelected()) g2.fillOval(rx + 4, cy - 4, 8, 8);
            g2.setFont(Theme.font(Font.BOLD, 14));
            g2.setColor(Theme.DARK);
            g2.drawString(title, rtl ? w - 42 - g2.getFontMetrics().stringWidth(title) : 42, cy - 2);
            g2.setFont(Theme.font(Font.PLAIN, 12));
            g2.setColor(Theme.MUTED);
            g2.drawString(hint, rtl ? w - 42 - g2.getFontMetrics().stringWidth(hint) : 42, cy + 14);
            g2.dispose();
        }
    }
}
