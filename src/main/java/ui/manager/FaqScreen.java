package ui.manager;

import ui.common.DashTile;
import ui.common.ApptParts;
import ui.common.Feedback;
import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.FaqDao;
import model.Faq;
import model.User;
import ui.common.Buttons;
import ui.common.FitPanel;
import ui.common.PageHeader;
import ui.common.RoundedPanel;
import ui.common.StatusChip;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Insets;
import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

/**
 * Manager page "Questions fréquentes": the answers to the questions students ask again and again.
 * Students read the published ones in "Aide" (and see matching ones while writing a request).
 * Only the manager's own service is shown and changed.
 */
public class FaqScreen extends JPanel {
    private static final int MAX_QUESTION = 200;
    private static final int MAX_ANSWER = 1500;

    private final User manager;
    private final Integer serviceId;
    private final FaqDao dao = new FaqDao();
    private List<Faq> faqs = new ArrayList<>();
    private Faq editing;                                 // null while adding

    private final JLabel countLabel = new JLabel(" ");
    private final JLabel message = new JLabel(" ");
    private final JPanel list = new FitPanel(null);
    private final JTextField search = new JTextField();
    private int filter;                                  // 0 = all, 1 = published, 2 = drafts
    private final JButton[] filterButtons = new JButton[3];
    private final DashTile[] tiles = new DashTile[3];
    private final JButton commonButton = Buttons.secondary(I18n.t("Ajouter les questions courantes"));

    private final RoundedPanel editor = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
    private final JLabel editorTitle = new JLabel(" ");
    private final JTextField questionField = new JTextField();
    private final JTextArea answerArea = new JTextArea(5, 20);
    private final JLabel questionCount = new JLabel(" ");
    private final JLabel answerCount = new JLabel(" ");
    private final JCheckBox publishedBox = new JCheckBox(I18n.t("Publiée : visible par les étudiants dans « Aide »"));
    private final JLabel editorError = new JLabel(" ");
    private final JButton saveButton = Buttons.primary(I18n.t("Enregistrer"));

    public FaqScreen(User manager) {
        this.manager = manager;
        this.serviceId = manager.serviceId();
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        add(new PageHeader(Crumbs.t("Mon service / Questions fréquentes"), I18n.t("Questions fréquentes"),
                I18n.t("Répondez une seule fois aux questions qui reviennent : les étudiants les lisent dans « Aide ».")));
        add(Box.createVerticalStrut(20));

        if (serviceId == null) {
            add(label(I18n.t("Aucun service n'est associé à ce compte."), Theme.BODY, Theme.MUTED));
            return;
        }

        // three numbers: all, published, drafts
        JPanel nums = new JPanel(new java.awt.GridLayout(1, 3, 16, 0));
        nums.setOpaque(false);
        nums.setAlignmentX(Component.LEFT_ALIGNMENT);
        tiles[0] = new DashTile(ApptParts.Glyph.BULB, Theme.PRIMARY, I18n.t("Questions"), () -> setFilter(0));
        tiles[1] = new DashTile(ApptParts.Glyph.CHECK, Theme.SUCCESS, I18n.t("Publiées"), () -> setFilter(1));
        tiles[2] = new DashTile(ApptParts.Glyph.DOC, Theme.WARNING, I18n.t("Brouillons"), () -> setFilter(2));
        for (DashTile t : tiles) nums.add(t);
        nums.setMaximumSize(new Dimension(Integer.MAX_VALUE, nums.getPreferredSize().height));
        add(nums);
        add(Box.createVerticalStrut(18));

        // search, filter, the two ways to add
        JPanel bar = new FitPanel(new BorderLayout(12, 0));
        bar.setAlignmentX(Component.LEFT_ALIGNMENT);
        search.putClientProperty("JTextField.placeholderText", I18n.t("Rechercher une question…"));
        search.putClientProperty("JTextField.showClearButton", true);
        search.setPreferredSize(new Dimension(260, 40));
        search.getAccessibleContext().setAccessibleName(I18n.t("Rechercher une question"));
        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { fill(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { fill(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { fill(); }
        });
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        left.setOpaque(false);
        left.add(search);
        left.add(Box.createHorizontalStrut(12));
        left.add(segmented());
        bar.add(left, BorderLayout.LINE_START);
        JButton add = Buttons.primary(I18n.t("+ Ajouter une question"));
        add.setPreferredSize(new Dimension(add.getPreferredSize().width, 40));
        add.addActionListener(e -> openEditor(null));
        commonButton.setPreferredSize(new Dimension(commonButton.getPreferredSize().width, 40));
        commonButton.setToolTipText(I18n.f("{0} questions que les étudiants posent à tous les services", model.CommonFaq.ITEMS.size()));
        commonButton.addActionListener(e -> addCommon());
        JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
        right.setOpaque(false);
        right.add(commonButton);
        right.add(add);
        bar.add(right, BorderLayout.LINE_END);
        add(bar);
        add(Box.createVerticalStrut(10));
        countLabel.setFont(Theme.font(Font.PLAIN, 13));
        countLabel.setForeground(Theme.MUTED);
        countLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(countLabel);
        message.setFont(Theme.font(Font.PLAIN, 13));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        message.setVisible(false);
        add(message);
        add(Box.createVerticalStrut(6));

        add(buildEditor());
        add(Box.createVerticalStrut(16));
        list.setLayout(new RtlBoxLayout(list, BoxLayout.Y_AXIS));
        list.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(list);
        add(Box.createVerticalGlue());
        reload();
    }

    // =====================================================================
    // Editor (inline card, the project's convention)
    // =====================================================================
    private JComponent buildEditor() {
        editor.setLayout(new RtlBoxLayout(editor, BoxLayout.Y_AXIS));
        editor.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));
        editor.setAlignmentX(Component.LEFT_ALIGNMENT);
        editorTitle.setFont(Theme.font(Font.BOLD, 18));
        editorTitle.setForeground(Theme.DARK);
        editorTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        editor.add(editorTitle);
        editor.add(Box.createVerticalStrut(14));

        editor.add(label(I18n.t("Question *"), Theme.font(Font.BOLD, 13), Theme.DARK));
        editor.add(Box.createVerticalStrut(6));
        questionField.putClientProperty("JTextField.placeholderText", I18n.t("Ex. Comment obtenir une attestation de scolarité ?"));
        questionField.putClientProperty("JTextField.padding", new Insets(0, 14, 0, 14));
        questionField.setFont(Theme.BODY);
        questionField.setBackground(Theme.CREAM);
        questionField.setAlignmentX(Component.LEFT_ALIGNMENT);
        questionField.setPreferredSize(new Dimension(100, 42));
        questionField.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        questionField.getAccessibleContext().setAccessibleName(I18n.t("Question"));
        editor.add(questionField);
        editor.add(Box.createVerticalStrut(4));
        editor.add(counterRow(questionCount));
        editor.add(Box.createVerticalStrut(10));

        editor.add(label(I18n.t("Réponse *"), Theme.font(Font.BOLD, 13), Theme.DARK));
        editor.add(Box.createVerticalStrut(6));
        answerArea.setLineWrap(true);
        answerArea.setWrapStyleWord(true);
        answerArea.setFont(Theme.BODY);
        answerArea.setForeground(Theme.DARK);
        answerArea.setBackground(Theme.CREAM);
        answerArea.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        answerArea.getAccessibleContext().setAccessibleName(I18n.t("Réponse"));
        RoundedPanel area = new RoundedPanel(12, Theme.CREAM, Theme.BORDER);
        area.setLayout(new BorderLayout());
        area.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        area.add(answerArea, BorderLayout.CENTER);
        area.setAlignmentX(Component.LEFT_ALIGNMENT);
        editor.add(area);
        editor.add(Box.createVerticalStrut(4));
        editor.add(counterRow(answerCount));
        editor.add(Box.createVerticalStrut(10));

        publishedBox.setOpaque(false);
        publishedBox.setFont(Theme.font(Font.PLAIN, 13));
        publishedBox.setForeground(Theme.DARK);
        publishedBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        editor.add(publishedBox);
        editor.add(Box.createVerticalStrut(10));
        editorError.setFont(Theme.font(Font.PLAIN, 13));
        editorError.setForeground(Theme.ERROR);
        editorError.setAlignmentX(Component.LEFT_ALIGNMENT);
        editor.add(editorError);
        editor.add(Box.createVerticalStrut(8));

        JButton cancel = Buttons.secondary(I18n.t("Annuler"));
        for (JButton b : new JButton[]{cancel, saveButton}) b.setPreferredSize(new Dimension(b.getPreferredSize().width, 42));
        cancel.addActionListener(e -> closeEditor());
        saveButton.addActionListener(e -> save());
        JPanel buttons = new FitPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        buttons.add(saveButton);
        buttons.add(Box.createHorizontalStrut(10));
        buttons.add(cancel);
        editor.add(buttons);

        DocumentListener counts = new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { updateCounts(); }
            @Override public void removeUpdate(DocumentEvent e) { updateCounts(); }
            @Override public void changedUpdate(DocumentEvent e) { updateCounts(); }
        };
        questionField.getDocument().addDocumentListener(counts);
        answerArea.getDocument().addDocumentListener(counts);
        editor.setVisible(false);
        return editor;
    }

    private static JPanel counterRow(JLabel counter) {
        JPanel row = new FitPanel(new BorderLayout());
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        counter.setFont(Theme.font(Font.PLAIN, 12));
        row.add(counter, BorderLayout.LINE_END);
        return row;
    }

    private void updateCounts() {
        int q = questionField.getText().length(), a = answerArea.getText().length();
        questionCount.setText(q + " / " + MAX_QUESTION);
        questionCount.setForeground(q > MAX_QUESTION ? Theme.ERROR : Theme.MUTED);
        answerCount.setText(a + " / " + MAX_ANSWER);
        answerCount.setForeground(a > MAX_ANSWER ? Theme.ERROR : Theme.MUTED);
    }

    private void openEditor(Faq f) {
        editing = f;
        editorTitle.setText(f == null ? I18n.t("Nouvelle question") : I18n.t("Modifier la question"));
        questionField.setText(f == null ? "" : f.question());
        answerArea.setText(f == null ? "" : f.answer());
        publishedBox.setSelected(f == null || f.published());
        editorError.setText(" ");
        updateCounts();
        editor.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        editor.setVisible(true);
        editor.setMaximumSize(new Dimension(Integer.MAX_VALUE, editor.getPreferredSize().height));
        revalidate();
        repaint();
        SwingUtilities.invokeLater(() -> {
            editor.scrollRectToVisible(new Rectangle(0, 0, editor.getWidth(), editor.getHeight()));
            questionField.requestFocusInWindow();
        });
    }

    private void closeEditor() {
        editor.setVisible(false);
        editing = null;
        revalidate();
        repaint();
    }

    private void save() {
        String q = questionField.getText().trim();
        String a = answerArea.getText().trim();
        boolean pub = publishedBox.isSelected();
        String problem = null;
        if (q.length() < 5) problem = I18n.t("Écrivez la question (5 caractères minimum).");
        else if (q.length() > MAX_QUESTION) problem = I18n.t("La question est trop longue (") + MAX_QUESTION + I18n.t(" caractères maximum).");
        else if (a.length() < 5) problem = I18n.t("Écrivez la réponse.");
        else if (a.length() > MAX_ANSWER) problem = I18n.t("La réponse est trop longue (") + MAX_ANSWER + I18n.t(" caractères maximum).");
        if (problem != null) {
            editorError.setText(problem);
            return;
        }
        final Faq target = editing;
        saveButton.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                if (target == null) dao.create(serviceId, q, a, pub, manager.id());
                else dao.update(target.id(), serviceId, q, a, pub, manager.id());
                return null;
            }
            @Override protected void done() {
                saveButton.setEnabled(true);
                try {
                    get();
                    closeEditor();
                    setMessage(target == null ? I18n.t("Question ajoutée") + (pub ? I18n.t(" et publiée.") : I18n.t(" en brouillon."))
                            : I18n.t("Question enregistrée."), false);
                    reload();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    editorError.setText(I18n.t("L'enregistrement a échoué. Vérifiez la connexion à la base de données."));
                }
            }
        }.execute();
    }

    // =====================================================================
    // List
    // =====================================================================
    private void reload() {
        new SwingWorker<List<Faq>, Void>() {
            @Override protected List<Faq> doInBackground() throws Exception { return dao.forService(serviceId); }
            @Override protected void done() {
                try {
                    faqs = get();
                    fill();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("Impossible de charger les questions."), true);
                }
            }
        }.execute();
    }

    private void fill() {
        list.removeAll();
        long published = faqs.stream().filter(Faq::published).count();
        tiles[0].set(String.valueOf(faqs.size()), I18n.t("dans ce service"));
        tiles[1].set(String.valueOf(published), I18n.t("visibles dans « Aide »"));
        tiles[2].set(String.valueOf(faqs.size() - published), I18n.t("cachées aux étudiants"));
        java.util.Set<String> have = new java.util.HashSet<>();
        for (Faq f : faqs) have.add(f.question().strip().toLowerCase());
        long missing = model.CommonFaq.ITEMS.stream().filter(qa -> !have.contains(qa[0].toLowerCase())).count();
        boolean offer = faqs.isEmpty() || (missing > 0 && faqs.size() < 5);   // the blue card offers them instead
        commonButton.setVisible(missing > 0 && !offer);
        commonButton.setText(I18n.f("Questions courantes ({0})", missing));
        String q = search.getText().strip().toLowerCase(I18n.locale());
        List<Integer> shown = new ArrayList<>();
        for (int i = 0; i < faqs.size(); i++) {
            Faq f = faqs.get(i);
            if (filter == 1 && !f.published() || filter == 2 && f.published()) continue;
            if (!q.isEmpty() && !(f.question() + " " + f.answer() + " " + I18n.data(f.question()) + " " + I18n.data(f.answer()))
                    .toLowerCase(I18n.locale()).contains(q)) continue;
            shown.add(i);
        }
        countLabel.setText(faqs.isEmpty() ? " " : shown.size() == faqs.size() ? " "
                : I18n.f("{0} sur {1} questions affichées", shown.size(), faqs.size()));
        countLabel.setVisible(!countLabel.getText().isBlank());
        if (offer) {                                                   // a head start: the common questions, one click
            list.add(suggestion((int) missing));
            list.add(Box.createVerticalStrut(12));
        }
        if (faqs.isEmpty()) {
            RoundedPanel empty = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
            empty.setLayout(new RtlBoxLayout(empty, BoxLayout.Y_AXIS));
            empty.setBorder(BorderFactory.createEmptyBorder(24, 24, 24, 24));
            empty.setAlignmentX(Component.LEFT_ALIGNMENT);
            empty.add(label(I18n.t("Commencez par la question qu'on vous pose le plus souvent."), Theme.font(Font.BOLD, 15), Theme.DARK));
            empty.add(Box.createVerticalStrut(6));
            empty.add(label(I18n.t("Les étudiants la verront dans « Aide », et aussi pendant qu'ils écrivent une demande sur le même sujet."),
                    Theme.font(Font.PLAIN, 13), Theme.MUTED));
            empty.setMaximumSize(new Dimension(Integer.MAX_VALUE, empty.getPreferredSize().height));
            list.add(empty);
        }
        for (int i : shown) {
            list.add(card(i));
            list.add(Box.createVerticalStrut(10));
        }
        if (!faqs.isEmpty() && shown.isEmpty()) {
            list.add(label(I18n.t("Aucune question ne correspond."), Theme.font(Font.PLAIN, 14), Theme.MUTED));
        }
        list.revalidate();
        list.repaint();
        revalidate();
    }

    /** One question: its number, the question and the answer, its status, and the actions on hover-friendly buttons. */
    private JComponent card(int index) {
        Faq f = faqs.get(index);
        RoundedPanel card = new RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new BorderLayout(16, 0));
        card.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 18));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseEntered(java.awt.event.MouseEvent e) { card.setBorderColor(Theme.ACCENT); }
            @Override public void mouseExited(java.awt.event.MouseEvent e) {
                if (card.getMousePosition(true) == null) card.setBorderColor(Theme.BORDER);
            }
        });

        String num = String.valueOf(index + 1);
        JLabel badge = new JLabel(num, JLabel.CENTER) {
            @Override protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(f.published() ? Theme.PEACH : Theme.NEUTRAL_BG);
                g2.fillOval(0, 0, getWidth() - 1, getHeight() - 1);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        badge.setFont(Theme.font(Font.BOLD, 14));
        badge.setForeground(f.published() ? Theme.PRIMARY_TEXT : Theme.MUTED);
        badge.setPreferredSize(new Dimension(36, 36));
        JPanel badgeBox = new JPanel(new BorderLayout());
        badgeBox.setOpaque(false);
        badgeBox.add(badge, BorderLayout.NORTH);
        card.add(badgeBox, BorderLayout.LINE_START);

        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new RtlBoxLayout(texts, BoxLayout.Y_AXIS));
        texts.add(ApptParts.para(I18n.data(f.question()), Theme.font(Font.BOLD, 15), Theme.DARK, 520));
        texts.add(Box.createVerticalStrut(6));
        String answer = I18n.data(f.answer());
        String preview = answer.length() > 260 ? answer.substring(0, 257) + "…" : answer;
        texts.add(ApptParts.para(preview, Theme.font(Font.PLAIN, 13), Theme.MUTED, 520));
        texts.add(Box.createVerticalStrut(10));
        JPanel meta = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        meta.setOpaque(false);
        meta.setAlignmentX(Component.LEFT_ALIGNMENT);
        meta.add(new ApptParts.Pill(f.published() ? I18n.t("Publiée") : I18n.t("Brouillon"),
                f.published() ? Theme.SUCCESS : Theme.MUTED));
        if (f.updatedAt() != null) {
            meta.add(Box.createHorizontalStrut(10));
            meta.add(label(I18n.f("Modifiée le {0}", f.updatedAt().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"))),
                    Theme.font(Font.PLAIN, 12), Theme.MUTED));
        }
        texts.add(meta);
        card.add(texts, BorderLayout.CENTER);

        JButton up = small("↑", I18n.t("Monter « ") + f.question() + " »");
        JButton down = small("↓", I18n.t("Descendre « ") + f.question() + " »");
        JButton edit = Buttons.secondary(I18n.t("Modifier"));
        JButton delete = new JButton(I18n.t("Supprimer"));
        delete.setFont(Theme.font(Font.BOLD, 13));
        delete.setForeground(Theme.ERROR);
        delete.setFocusPainted(false);
        delete.putClientProperty("FlatLaf.style", "borderWidth: 0; arc: 12; background: " + hex(Theme.SURFACE)
                + "; hoverBackground: " + hex(Theme.ERROR_BG) + "; pressedBackground: " + hex(Theme.ERROR_BG));
        for (JButton b : new JButton[]{edit, delete}) b.setPreferredSize(new Dimension(b.getPreferredSize().width + 4, 36));
        up.setEnabled(index > 0 && filter == 0 && search.getText().isBlank());
        down.setEnabled(index < faqs.size() - 1 && filter == 0 && search.getText().isBlank());
        up.addActionListener(e -> reorder(index, index - 1));
        down.addActionListener(e -> reorder(index, index + 1));
        edit.addActionListener(e -> openEditor(f));
        delete.addActionListener(e -> delete(f));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.TRAILING, 6, 0));
        actions.setOpaque(false);
        actions.add(up);
        actions.add(down);
        actions.add(edit);
        actions.add(delete);
        JPanel actionsBox = new JPanel(new BorderLayout());
        actionsBox.setOpaque(false);
        actionsBox.add(actions, BorderLayout.NORTH);
        card.add(actionsBox, BorderLayout.LINE_END);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    /** The blue card that offers the common questions while the list is short. */
    private JComponent suggestion(int missing) {
        RoundedPanel c = new RoundedPanel(18, Theme.PEACH, Theme.ACCENT);
        c.setLayout(new BorderLayout(16, 0));
        c.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        ApptParts.Glyph g = new ApptParts.Glyph(ApptParts.Glyph.BULB);
        JPanel iconBox = new JPanel(new BorderLayout());
        iconBox.setOpaque(false);
        iconBox.add(ApptParts.circled(g), BorderLayout.NORTH);
        c.add(iconBox, BorderLayout.LINE_START);
        JPanel w = new JPanel();
        w.setOpaque(false);
        w.setLayout(new RtlBoxLayout(w, BoxLayout.Y_AXIS));
        w.add(label(I18n.f("Gagnez du temps : {0} questions courantes prêtes à l'emploi", missing), Theme.font(Font.BOLD, 15), Theme.PRIMARY_TEXT));
        w.add(Box.createVerticalStrut(4));
        w.add(ApptParts.para(I18n.t("Prise de rendez-vous, annulation, documents à apporter, liste d'attente, retard, mot de passe… Vous pourrez ensuite les modifier ou les cacher."),
                Theme.font(Font.PLAIN, 13), Theme.DARK, 560));
        c.add(w, BorderLayout.CENTER);
        JButton go = Buttons.primary(I18n.t("Les ajouter"));
        go.setPreferredSize(new Dimension(go.getPreferredSize().width + 10, 40));
        go.addActionListener(e -> addCommon());
        JPanel goBox = new JPanel(new BorderLayout());
        goBox.setOpaque(false);
        goBox.add(go, BorderLayout.NORTH);
        c.add(goBox, BorderLayout.LINE_END);
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
        return c;
    }

    private void addCommon() {
        Feedback.busy(commonButton, true, null);
        new SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() throws Exception { return dao.addCommon(serviceId, manager.id()); }
            @Override protected void done() {
                Feedback.busy(commonButton, false, null);
                try {
                    int n = get();
                    setMessage(n == 0 ? I18n.t("Toutes les questions courantes sont déjà là.")
                            : I18n.f("{0} questions ajoutées et publiées. Modifiez celles qui ne correspondent pas à votre service.", n), false);
                    reload();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("L'ajout a échoué."), true);
                }
            }
        }.execute();
    }

    /** "Toutes | Publiées | Brouillons". */
    private JComponent segmented() {
        JPanel track = new JPanel() {
            @Override protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.isDark() ? Theme.SOFT : Theme.NEUTRAL_BG);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                g2.dispose();
            }
        };
        track.setOpaque(false);
        track.setLayout(new BoxLayout(track, BoxLayout.LINE_AXIS));
        track.setBorder(BorderFactory.createEmptyBorder(3, 3, 3, 3));
        String[] names = {I18n.t("Toutes"), I18n.t("Publiées"), I18n.t("Brouillons")};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            JButton b = new JButton(names[i]);
            b.setFont(Theme.font(Font.BOLD, 13));
            b.setFocusPainted(false);
            b.putClientProperty("FlatLaf.style", "arc: 9; borderWidth: 0; focusWidth: 0");
            b.setPreferredSize(new Dimension(b.getPreferredSize().width + 6, 32));
            b.addActionListener(e -> setFilter(k));
            filterButtons[i] = b;
            track.add(b);
        }
        restyleFilters();
        return track;
    }

    private void setFilter(int f) {
        filter = f;
        restyleFilters();
        fill();
    }

    private void restyleFilters() {
        for (int i = 0; i < 3; i++) {
            if (filterButtons[i] == null) continue;
            boolean on = i == filter;
            filterButtons[i].setBackground(on ? (Theme.isDark() ? new Color(0x636366) : Theme.SURFACE) : (Theme.isDark() ? Theme.SOFT : Theme.NEUTRAL_BG));
            filterButtons[i].setForeground(on ? Theme.DARK : Theme.MUTED);
        }
    }

    private static String hex(Color c) { return String.format("#%06X", c.getRGB() & 0xFFFFFF); }

    private static JButton small(String text, String name) {
        JButton b = Buttons.secondary(text);
        if (text.length() == 1) b.setFont(Theme.symbolFont(Font.BOLD, 16));   // ↑ ↓ are not in the Arabic font
        b.setPreferredSize(new Dimension(42, 38));
        b.setToolTipText(name);
        b.getAccessibleContext().setAccessibleName(name);
        return b;
    }

    private void reorder(int from, int to) {
        Faq a = faqs.get(from), b = faqs.get(to);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                dao.swap(a, b, serviceId);
                return null;
            }
            @Override protected void done() {
                try {
                    get();
                    reload();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("Le déplacement a échoué."), true);
                }
            }
        }.execute();
    }

    private void delete(Faq f) {
        int ok = JOptionPane.showConfirmDialog(this, I18n.t("Supprimer cette question ?\n« ") + f.question() + " »",
                I18n.t("Confirmation"), JOptionPane.YES_NO_OPTION);
        if (ok != JOptionPane.YES_OPTION) return;
        new SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() throws Exception { return dao.delete(f.id(), serviceId); }
            @Override protected void done() {
                try {
                    get();
                    if (editing != null && editing.id() == f.id()) closeEditor();
                    setMessage(I18n.t("Question supprimée."), false);
                    reload();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("La suppression a échoué."), true);
                }
            }
        }.execute();
    }

    // =====================================================================
    // Helpers
    // =====================================================================
    private void setMessage(String text, boolean error) {
        message.setVisible(true);
        message.setText(text);
        Feedback.fadeIn(message, error ? Theme.ERROR : Theme.SUCCESS);
    }

    static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}
