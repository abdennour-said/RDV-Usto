package ui.support;

import dao.SupportDao;
import model.Ticket;
import model.TicketMessage;
import model.User;
import ui.assistant.OneShot;
import ui.common.Buttons;
import ui.common.I18n;
import ui.common.NotificationCenter;
import ui.common.RoundedPanel;
import ui.common.RtlBoxLayout;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.event.KeyEvent;
import java.util.List;

/**
 * The conversation of one help request, as both sides see it: the assistant conversation it came from
 * (folded, when there is one), the messages (the reader's own on the trailing side), and a box to answer.
 * Used by the support member's request page and by the student's "Support" page.
 */
public class TicketThread extends JPanel {
    private final User reader;
    private final Ticket ticket;
    private final Runnable changed;                       // after a message is sent: the page reloads its list
    private final SupportDao dao = new SupportDao();
    private final JPanel messages = new JPanel();
    private final JTextArea reply = new JTextArea(4, 40);
    private final JButton send = Buttons.primary(I18n.t("Envoyer"));
    private final JLabel status = SupportUi.label(" ", Theme.font(Font.PLAIN, 13), Theme.MUTED);
    // support only: answer the student, or write a note that only the support team reads
    private final javax.swing.JToggleButton toStudent = new javax.swing.JToggleButton(I18n.t("Réponse à l'étudiant"), true);
    private final javax.swing.JToggleButton note = new javax.swing.JToggleButton(I18n.t("Note interne"));

    public TicketThread(User reader, Ticket ticket, Runnable changed) {
        this.reader = reader;
        this.ticket = ticket;
        this.changed = changed;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setAlignmentX(Component.LEFT_ALIGNMENT);

        if (ticket.transcript() != null && !ticket.transcript().isBlank()) {
            add(transcriptCard());
            add(Box.createVerticalStrut(16));
        }
        messages.setOpaque(false);
        messages.setLayout(new RtlBoxLayout(messages, BoxLayout.Y_AXIS));
        messages.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(messages);
        add(Box.createVerticalStrut(12));
        add(replyBox());
        add(Box.createVerticalStrut(72));                     // room under "Envoyer": the round assistant button floats there
        load();
    }

    /** "Conversation avec l'assistant": folded, opened with one click (the support member reads it first). */
    private JComponent transcriptCard() {
        RoundedPanel card = new RoundedPanel(14, Theme.HIGHLIGHT, Theme.WARM_BORDER);
        card.setLayout(new RtlBoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        JButton toggle = new JButton(I18n.t("Voir la conversation avec Maw3idi"));
        toggle.setFont(Theme.font(Font.BOLD, 13));
        toggle.setForeground(Theme.PRIMARY_TEXT);
        toggle.setContentAreaFilled(false);
        toggle.setBorderPainted(false);
        toggle.setFocusPainted(true);
        toggle.setAlignmentX(Component.LEFT_ALIGNMENT);
        toggle.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        JLabel note = SupportUi.label(I18n.t("Cette demande vient de Maw3idi : l'étudiant n'a pas à tout réexpliquer."),
                Theme.font(Font.PLAIN, 12), Theme.MUTED);
        JLabel text = SupportUi.label(SupportUi.wrap(ticket.transcript(), 560), Theme.font(Font.PLAIN, 13), Theme.DARK);
        text.setVisible(false);
        toggle.addActionListener(e -> {
            text.setVisible(!text.isVisible());
            toggle.setText(text.isVisible() ? I18n.t("Masquer la conversation avec Maw3idi")
                    : I18n.t("Voir la conversation avec Maw3idi"));
            revalidate();
            repaint();
        });
        card.add(toggle);
        card.add(note);
        card.add(Box.createVerticalStrut(8));
        card.add(text);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        return card;
    }

    private JComponent replyBox() {
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        reply.setLineWrap(true);
        reply.setWrapStyleWord(true);
        reply.setFont(Theme.BODY);
        reply.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        reply.putClientProperty("JTextArea.placeholderText", reader.role() == model.Role.SUPPORT
                ? I18n.t("Votre réponse à l'étudiant…") : I18n.t("Votre message au support…"));
        reply.getAccessibleContext().setAccessibleName(I18n.t("Votre message"));
        // Ctrl+Entrée (Cmd+Entrée on a Mac) sends; Entrée alone goes to the next line
        reply.getInputMap().put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx()), "send");
        reply.getActionMap().put("send", new javax.swing.AbstractAction() {
            @Override public void actionPerformed(java.awt.event.ActionEvent e) { sendReply(); }
        });
        JScrollPane scroll = new JScrollPane(reply);
        scroll.setBorder(BorderFactory.createLineBorder(Theme.FIELD_BORDER));
        if (reader.role() == model.Role.SUPPORT) {
            JPanel head = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            head.setOpaque(false);
            javax.swing.ButtonGroup group = new javax.swing.ButtonGroup();
            for (javax.swing.JToggleButton b : new javax.swing.JToggleButton[]{toStudent, note}) {
                b.setFont(Theme.font(Font.BOLD, 13));
                b.setFocusPainted(false);
                b.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
                group.add(b);
                head.add(b);
                head.add(Box.createHorizontalStrut(6));
            }
            JLabel hint = SupportUi.label(" ", Theme.font(Font.PLAIN, 12), Theme.MUTED);
            head.add(Box.createHorizontalStrut(8));
            head.add(hint);
            Runnable mode = () -> {
                boolean internal = note.isSelected();
                reply.setBackground(internal ? Theme.HIGHLIGHT : Theme.SURFACE);
                reply.putClientProperty("JTextArea.placeholderText", internal
                        ? I18n.t("Une note pour l'équipe support : l'étudiant ne la verra pas…") : I18n.t("Votre réponse à l'étudiant…"));
                hint.setText(internal ? I18n.t("Invisible pour l'étudiant.") : I18n.t("L'étudiant est prévenu."));
                send.setText(internal ? I18n.t("Ajouter la note") : I18n.t("Envoyer"));
                reply.repaint();
            };
            toStudent.addActionListener(e -> mode.run());
            note.addActionListener(e -> mode.run());
            mode.run();
            // "Proposer une réponse": the AI writes a draft in the box; the member reads it and sends it themself
            JButton draft = SupportUi.button(I18n.t("Proposer une réponse (IA)"), false);
            draft.setToolTipText(I18n.t("L'IA lit la demande, la conversation et l'activité du compte, puis écrit un brouillon. Rien n'est envoyé sans vous."));
            draft.addActionListener(e -> draftReply(draft));
            JPanel top = new JPanel(new BorderLayout(12, 0));
            top.setOpaque(false);
            top.add(head, BorderLayout.CENTER);
            JPanel end = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
            end.setOpaque(false);
            end.add(draft);
            top.add(end, BorderLayout.LINE_END);
            p.add(top, BorderLayout.NORTH);
        } else {
            p.add(SupportUi.label(I18n.t("Répondre"), Theme.font(Font.BOLD, 14), Theme.DARK), BorderLayout.NORTH);
        }
        p.add(scroll, BorderLayout.CENTER);
        send.addActionListener(e -> sendReply());
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        row.add(status, BorderLayout.CENTER);
        JPanel end = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        end.setOpaque(false);
        end.add(send);
        row.add(end, BorderLayout.LINE_END);
        p.add(row, BorderLayout.SOUTH);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height + 20));
        return p;
    }

    private void load() {
        new SwingWorker<List<TicketMessage>, Void>() {
            @Override protected List<TicketMessage> doInBackground() throws Exception { return dao.messages(ticket.id(), reader); }
            @Override protected void done() {
                messages.removeAll();
                try {
                    for (TicketMessage m : get()) addMessage(m);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    messages.add(SupportUi.label(I18n.t("Impossible de charger les messages."), Theme.font(Font.PLAIN, 13), Theme.ERROR));
                }
                messages.revalidate();
                messages.repaint();
            }
        }.execute();
    }

    private void addMessage(TicketMessage m) {
        if (m.internal()) {
            addNote(m);
            return;
        }
        boolean mine = m.authorId() == reader.id();
        Color bg = mine ? Theme.PRIMARY : Theme.SURFACE;
        Color fg = mine ? Color.WHITE : Theme.DARK;
        RoundedPanel bubble = new RoundedPanel(16, bg, mine ? null : Theme.BORDER);
        bubble.setLayout(new RtlBoxLayout(bubble, BoxLayout.Y_AXIS));
        bubble.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        String who = mine ? I18n.t("Vous") : m.fromSupport() ? I18n.f("{0} · Support", m.authorName()) : m.authorName();
        JLabel head = SupportUi.label(who + "  ·  " + NotificationCenter.when(m.createdAt()), Theme.font(Font.BOLD, 12),
                mine ? new Color(255, 255, 255, 200) : Theme.MUTED);
        JLabel body = SupportUi.label(SupportUi.wrap(m.body(), 460), Theme.BODY, fg);
        body.getAccessibleContext().setAccessibleName(who + " : " + m.body());
        bubble.add(head);
        bubble.add(Box.createVerticalStrut(4));
        bubble.add(body);
        JPanel row = new JPanel(new FlowLayout(mine ? FlowLayout.TRAILING : FlowLayout.LEADING, 0, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(bubble);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        messages.add(row);
        messages.add(Box.createVerticalStrut(10));
    }

    /** An internal note: full width, yellow, marked "Note interne" (only support members ever receive these). */
    private void addNote(TicketMessage m) {
        RoundedPanel box = new RoundedPanel(12, Theme.WARNING_BG, Theme.WARM_BORDER);
        box.setLayout(new RtlBoxLayout(box, BoxLayout.Y_AXIS));
        box.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        String who = m.authorId() == reader.id() ? I18n.t("Vous") : m.authorName();
        box.add(SupportUi.label(I18n.t("Note interne") + "  ·  " + who + "  ·  " + NotificationCenter.when(m.createdAt())
                + "  ·  " + I18n.t("invisible pour l'étudiant"), Theme.font(Font.BOLD, 12), Theme.WARNING));
        box.add(Box.createVerticalStrut(4));
        JLabel body = SupportUi.label(SupportUi.wrap(m.body(), 620), Theme.BODY, Theme.DARK);
        body.getAccessibleContext().setAccessibleName(I18n.t("Note interne") + " : " + m.body());
        box.add(body);
        box.setMaximumSize(new Dimension(Integer.MAX_VALUE, box.getPreferredSize().height));
        messages.add(box);
        messages.add(Box.createVerticalStrut(10));
    }

    /** Asks the AI for a draft of the reply and puts it in the box (replacing what was typed, after asking). */
    private void draftReply(JButton b) {
        if (!reply.getText().isBlank() && javax.swing.JOptionPane.showConfirmDialog(this,
                I18n.t("Remplacer le texte déjà écrit par le brouillon de l'IA ?"), I18n.t("Proposer une réponse (IA)"),
                javax.swing.JOptionPane.OK_CANCEL_OPTION) != javax.swing.JOptionPane.OK_OPTION) return;
        b.setEnabled(false);
        status.setForeground(Theme.MUTED);
        status.setText(I18n.t("L'IA rédige un brouillon…"));
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws Exception { return ReplyDraft.write(ticket, reader); }
            @Override protected void done() {
                b.setEnabled(true);
                try {
                    String text = get();
                    toStudent.doClick();                                  // a draft is always a reply to the student
                    reply.setText(text);
                    reply.setCaretPosition(0);
                    reply.requestFocusInWindow();
                    status.setForeground(Theme.ACCENT);
                    status.setText(I18n.t("Brouillon proposé par l'IA : relisez-le et corrigez-le avant d'envoyer."));
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    status.setForeground(Theme.ERROR);
                    status.setText(cause instanceof OneShot.AiException ? cause.getMessage() : I18n.t("Maw3idi n'a pas pu répondre."));
                    if (!(cause instanceof OneShot.AiException)) ex.printStackTrace();
                }
            }
        }.execute();
    }

    private void sendReply() {
        String text = reply.getText().strip();
        if (text.isEmpty() || !send.isEnabled()) return;
        boolean internal = reader.role() == model.Role.SUPPORT && note.isSelected();
        send.setEnabled(false);
        status.setText(I18n.t("Envoi…"));
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                dao.reply(ticket.id(), reader, text, internal);
                return null;
            }
            @Override protected void done() {
                send.setEnabled(true);
                try {
                    get();
                    reply.setText("");
                    status.setForeground(Theme.SUCCESS);
                    status.setText(internal ? I18n.t("Note interne ajoutée (l'étudiant ne la voit pas).")
                            : reader.role() == model.Role.SUPPORT ? I18n.t("Réponse envoyée : l'étudiant est prévenu.")
                            : I18n.t("Message envoyé au support."));
                    load();
                    if (changed != null && !internal) changed.run();       // a note changes nothing for the request
                } catch (Exception ex) {
                    ex.printStackTrace();
                    status.setForeground(Theme.ERROR);
                    status.setText(I18n.t("Le message n'a pas pu être envoyé."));
                }
            }
        }.execute();
    }
}
