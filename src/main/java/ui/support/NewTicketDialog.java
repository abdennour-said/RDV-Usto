package ui.support;

import dao.SupportDao;
import model.TicketCategory;
import model.User;
import ui.common.Buttons;
import ui.common.I18n;
import ui.common.RoundedPanel;
import ui.common.RtlBoxLayout;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Insets;
import java.awt.event.KeyEvent;
import java.util.function.IntConsumer;

/**
 * "Contacter le support": a student writes a subject, chooses what it is about and explains. From the
 * assistant ("Parler au support") the conversation is attached, so the student does not explain twice.
 */
public final class NewTicketDialog {
    private NewTicketDialog() {}

    /**
     * @param transcript the assistant conversation to attach (null: none)
     * @param onSent     receives the new request's id
     */
    public static void show(Component parent, User student, String subject, TicketCategory category,
                            String transcript, IntConsumer onSent) {
        JDialog d = new JDialog(SwingUtilities.getWindowAncestor(parent), I18n.t("Contacter le support"),
                JDialog.ModalityType.APPLICATION_MODAL);
        JTextField[] first = new JTextField[1];
        JComponent[] bodyRef = new JComponent[1];
        d.setContentPane(build(d, student, subject, category, transcript, onSent, first, bodyRef));
        d.getRootPane().setDefaultButton(null);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.pack();
        d.setSize(Math.max(d.getWidth(), 560), d.getHeight());
        d.setLocationRelativeTo(parent);
        d.applyComponentOrientation(I18n.rtl() ? java.awt.ComponentOrientation.RIGHT_TO_LEFT : java.awt.ComponentOrientation.LEFT_TO_RIGHT);
        SwingUtilities.invokeLater(() -> (first[0].getText().isEmpty() ? first[0] : bodyRef[0]).requestFocusInWindow());
        d.setVisible(true);
    }

    /** The dialog's content (also used to draw it for the report without opening a window). */
    public static JPanel build(JDialog d, User student, String subject, TicketCategory category, String transcript,
                               IntConsumer onSent, JTextField[] firstField, JComponent[] bodyField) {
        JPanel root = new JPanel(new java.awt.BorderLayout());
        root.setBackground(Theme.SURFACE);
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(BorderFactory.createEmptyBorder(26, 30, 18, 30));

        // header: a tinted icon tile, the title, a promise and how fast an answer comes
        JPanel head = new JPanel(new java.awt.BorderLayout(14, 0));
        head.setOpaque(false);
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel tileBox = new JPanel(new java.awt.BorderLayout());
        tileBox.setOpaque(false);
        tileBox.add(new HelpTile(), java.awt.BorderLayout.NORTH);
        head.add(tileBox, java.awt.BorderLayout.LINE_START);
        JPanel words = new JPanel();
        words.setOpaque(false);
        words.setLayout(new RtlBoxLayout(words, BoxLayout.Y_AXIS));
        words.add(SupportUi.label(I18n.t("Contacter le support"), Theme.font(Font.BOLD, 22), Theme.DARK));
        words.add(Box.createVerticalStrut(4));
        words.add(new ui.common.WrapText(I18n.t("Une personne de l'équipe support vous répond ici et dans vos notifications, en général dans la journée."),
                Theme.font(Font.PLAIN, 13), Theme.MUTED, 400));
        words.add(Box.createVerticalStrut(8));
        JPanel pills = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        pills.setOpaque(false);
        pills.setAlignmentX(Component.LEFT_ALIGNMENT);
        pills.add(new ui.common.ApptParts.Pill(I18n.t("Réponse en général dans la journée"), Theme.SUCCESS));
        words.add(pills);
        head.add(words, java.awt.BorderLayout.CENTER);
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, head.getPreferredSize().height));
        p.add(head);
        p.add(Box.createVerticalStrut(20));

        if (transcript != null) {
            RoundedPanel note = new RoundedPanel(12, Theme.SUCCESS_BG, null);
            note.setLayout(new java.awt.BorderLayout());
            note.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
            note.setAlignmentX(Component.LEFT_ALIGNMENT);
            note.add(new ui.common.WrapText(I18n.t("Votre conversation avec Maw3idi sera jointe : vous n'avez pas à tout réexpliquer."),
                    Theme.font(Font.PLAIN, 13), Theme.SUCCESS, 440), java.awt.BorderLayout.CENTER);
            note.setMaximumSize(new Dimension(Integer.MAX_VALUE, note.getPreferredSize().height));
            p.add(note);
            p.add(Box.createVerticalStrut(16));
        }

        // what it is about: four tiles instead of a drop-down (one click, everything visible)
        TicketCategory[] chosen = {category == null ? TicketCategory.OTHER : category};
        p.add(SupportUi.label(I18n.t("De quoi s'agit-il ?"), Theme.font(Font.BOLD, 13), Theme.DARK));
        p.add(Box.createVerticalStrut(6));
        JPanel grid = new JPanel(new java.awt.GridLayout(2, 2, 10, 10));
        grid.setOpaque(false);
        grid.setAlignmentX(Component.LEFT_ALIGNMENT);
        javax.swing.ButtonGroup group = new javax.swing.ButtonGroup();
        int[] glyphs = {ui.common.ApptParts.Glyph.PERSON, ui.common.ApptParts.Glyph.CAL, ui.common.ApptParts.Glyph.DOC, ui.common.ApptParts.Glyph.BULB};
        TicketCategory[] all = TicketCategory.values();
        for (int k = 0; k < all.length; k++) {
            TicketCategory c = all[k];
            CategoryTile t = new CategoryTile(c.label(), glyphs[Math.min(k, glyphs.length - 1)]);
            t.setSelected(c == chosen[0]);
            t.addActionListener(e -> chosen[0] = c);
            group.add(t);
            grid.add(t);
        }
        grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, grid.getPreferredSize().height));
        p.add(grid);
        p.add(Box.createVerticalStrut(16));

        JTextField subjectField = new JTextField(subject == null ? "" : subject);
        subjectField.setFont(Theme.BODY);
        subjectField.putClientProperty("JTextField.placeholderText", I18n.t("Ex. Je n'arrive pas à me connecter"));
        subjectField.putClientProperty("JTextField.padding", new Insets(0, 12, 0, 12));
        subjectField.putClientProperty("FlatLaf.style", "arc: 12");
        subjectField.getAccessibleContext().setAccessibleName(I18n.t("Sujet"));
        firstField[0] = subjectField;
        p.add(field(I18n.t("Sujet"), subjectField, 42));
        p.add(Box.createVerticalStrut(14));

        JTextArea body = new JTextArea(5, 36);
        body.setLineWrap(true);
        body.setWrapStyleWord(true);
        body.setFont(Theme.BODY);
        body.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        body.putClientProperty("JTextArea.placeholderText", transcript != null
                ? I18n.t("Ajoutez un détail si vous voulez (facultatif)…") : I18n.t("Expliquez votre problème…"));
        body.getAccessibleContext().setAccessibleName(I18n.t("Message"));
        bodyField[0] = body;
        JScrollPane scroll = new JScrollPane(body);
        scroll.putClientProperty("FlatLaf.style", "arc: 12");
        p.add(field(I18n.t("Message"), scroll, 130));
        p.add(Box.createVerticalStrut(4));
        JLabel counter = SupportUi.label("\u200E0 / 1000\u200E", Theme.font(Font.PLAIN, 12), Theme.MUTED);
        counter.setBorder(BorderFactory.createEmptyBorder(0, 6, 0, 6));
        JPanel counterRow = new JPanel(new java.awt.BorderLayout());
        counterRow.setOpaque(false);
        counterRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        counterRow.add(new ui.common.WrapText(I18n.t("Plus vous donnez de détails, plus la réponse est rapide."), Theme.font(Font.PLAIN, 12), Theme.MUTED, 380), java.awt.BorderLayout.CENTER);   // wraps: never clipped in Arabic
        counterRow.add(counter, java.awt.BorderLayout.LINE_END);
        counterRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, counterRow.getPreferredSize().height));
        p.add(counterRow);
        body.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            private void count() {
                int n = body.getDocument().getLength();
                counter.setText("\u200E" + n + " / 1000\u200E");
                counter.setForeground(n > 1000 ? Theme.ERROR : Theme.MUTED);
            }
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { count(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { count(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { count(); }
        });
        p.add(Box.createVerticalStrut(16));

        // consent: support may look at the account (read only) while the request is open; can be withdrawn
        RoundedPanel consentCard = new RoundedPanel(14, Theme.SOFT, null);
        consentCard.setLayout(new java.awt.BorderLayout(10, 0));
        consentCard.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        consentCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        javax.swing.JCheckBox consent = new javax.swing.JCheckBox();
        consent.setOpaque(false);
        consent.getAccessibleContext().setAccessibleName(I18n.t("J'autorise le support à consulter mon compte (lecture seule) pour cette demande"));
        JPanel checkBox = new JPanel(new java.awt.BorderLayout());
        checkBox.setOpaque(false);
        checkBox.add(consent, java.awt.BorderLayout.NORTH);
        consentCard.add(checkBox, java.awt.BorderLayout.LINE_START);
        JPanel consentWords = new JPanel();
        consentWords.setOpaque(false);
        consentWords.setLayout(new RtlBoxLayout(consentWords, BoxLayout.Y_AXIS));
        ui.common.WrapText consentTitle = new ui.common.WrapText(I18n.t("J'autorise le support à consulter mon compte (lecture seule) pour cette demande"),
                Theme.font(Font.BOLD, 13), Theme.DARK, 420);
        consentTitle.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        consentTitle.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) { consent.doClick(0); }
        });
        consentWords.add(consentTitle);
        consentWords.add(Box.createVerticalStrut(3));
        consentWords.add(new ui.common.WrapText(I18n.t("Le support voit alors vos rendez-vous et notifications sans rien pouvoir modifier. Chaque consultation vous est signalée."),
                Theme.font(Font.PLAIN, 12), Theme.MUTED, 420));
        consentCard.add(consentWords, java.awt.BorderLayout.CENTER);
        consentCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, consentCard.getPreferredSize().height));
        p.add(consentCard);
        p.add(Box.createVerticalStrut(8));

        JLabel error = SupportUi.label(" ", Theme.font(Font.PLAIN, 13), Theme.ERROR);
        p.add(error);
        root.add(p, java.awt.BorderLayout.CENTER);

        JButton cancel = Buttons.secondary(I18n.t("Annuler"));
        JButton send = Buttons.primary(I18n.t("Envoyer au support"));
        cancel.setPreferredSize(new Dimension(cancel.getPreferredSize().width + 8, 42));
        send.setPreferredSize(new Dimension(send.getPreferredSize().width + 8, 42));
        cancel.addActionListener(e -> d.dispose());
        send.addActionListener(e -> {
            String s = subjectField.getText().strip();
            String text = body.getText().strip();
            if (s.isEmpty()) {
                error.setText(I18n.t("Écrivez un sujet."));
                subjectField.requestFocusInWindow();
                return;
            }
            if (text.isEmpty() && transcript == null) {
                error.setText(I18n.t("Expliquez votre problème en quelques mots."));
                body.requestFocusInWindow();
                return;
            }
            // from the assistant the message may stay empty: the conversation says it all
            String message = text.isEmpty() ? I18n.t("(Voir la conversation avec Maw3idi.)") : text;
            TicketCategory c = chosen[0];
            boolean allowed = consent.isSelected();
            send.setEnabled(false);
            error.setText(" ");
            new SwingWorker<Integer, Void>() {
                @Override protected Integer doInBackground() throws Exception {
                    return new SupportDao().create(student.id(), s, c, message, transcript, allowed);
                }
                @Override protected void done() {
                    try {
                        int id = get();
                        d.dispose();
                        onSent.accept(id);
                    } catch (Exception ex) {
                        ex.printStackTrace();
                        send.setEnabled(true);
                        error.setText(I18n.t("La demande n'a pas pu être envoyée. Vérifiez la connexion à la base de données."));
                    }
                }
            }.execute();
        });
        // footer on a quiet band, separated by a line
        JPanel foot = new JPanel(new java.awt.BorderLayout());
        foot.setBackground(Theme.CREAM);
        foot.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(14, 30, 14, 30)));
        JLabel esc = SupportUi.label(I18n.t("Échap pour fermer"), Theme.font(Font.PLAIN, 12), Theme.MUTED);
        foot.add(esc, java.awt.BorderLayout.LINE_START);
        JPanel end = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
        end.setOpaque(false);
        end.add(cancel);
        end.add(send);
        foot.add(end, java.awt.BorderLayout.LINE_END);
        root.add(foot, java.awt.BorderLayout.SOUTH);
        return root;
    }

    /** The 46 px tile of the header: a speech bubble with a question mark, on the accent tint. */
    private static final class HelpTile extends JComponent {
        HelpTile() { setPreferredSize(new Dimension(46, 46)); }
        @Override protected void paintComponent(java.awt.Graphics g) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(Theme.PEACH);
            g2.fillRoundRect(0, 0, 46, 46, 14, 14);
            g2.setColor(Theme.ACCENT);
            g2.setStroke(new java.awt.BasicStroke(2f, java.awt.BasicStroke.CAP_ROUND, java.awt.BasicStroke.JOIN_ROUND));
            g2.drawRoundRect(12, 13, 22, 16, 8, 8);
            g2.drawLine(17, 29, 15, 34);
            g2.drawLine(15, 34, 22, 29);
            g2.setFont(Theme.font(Font.BOLD, 12));
            java.awt.FontMetrics fm = g2.getFontMetrics();
            g2.drawString("?", 23 - fm.stringWidth("?") / 2, 21 + fm.getAscent() / 2 - 1);
            g2.dispose();
        }
    }

    /** One category: icon and name in a rounded tile; the chosen one is tinted with an accent border. */
    private static final class CategoryTile extends javax.swing.JToggleButton {
        CategoryTile(String text, int glyph) {
            super(text);
            ui.common.ApptParts.Glyph icon = new ui.common.ApptParts.Glyph(glyph);
            icon.color = Theme.ACCENT;
            setIcon(icon);
            setIconTextGap(10);
            setFont(Theme.font(Font.BOLD, 13));
            setForeground(Theme.DARK);
            setHorizontalAlignment(LEADING);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            getModel().addChangeListener(e -> repaint());
        }
        @Override protected void paintComponent(java.awt.Graphics g) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean on = isSelected();
            g2.setColor(on ? Theme.PEACH : getModel().isRollover() ? Theme.HOVER : Theme.SURFACE);
            g2.fillRoundRect(0, 0, w - 1, h - 1, 12, 12);
            g2.setColor(on || isFocusOwner() ? Theme.ACCENT : Theme.BORDER);
            g2.setStroke(new java.awt.BasicStroke(on ? 1.6f : 1f));
            g2.drawRoundRect(1, 1, w - 3, h - 3, 12, 12);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    private static JComponent field(String title, JComponent input, int height) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(SupportUi.label(title, Theme.font(Font.BOLD, 13), Theme.DARK));
        p.add(Box.createVerticalStrut(4));
        input.setAlignmentX(Component.LEFT_ALIGNMENT);
        input.setPreferredSize(new Dimension(420, height));
        input.setMaximumSize(new Dimension(Integer.MAX_VALUE, height));
        p.add(input);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
        return p;
    }
}
