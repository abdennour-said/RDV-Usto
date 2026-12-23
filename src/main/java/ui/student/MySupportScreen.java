package ui.student;

import ui.common.EmptyState;
import dao.SupportDao;
import model.Ticket;
import model.User;
import ui.common.A11y;
import ui.common.Buttons;
import ui.common.I18n;
import ui.common.NotificationCenter;
import ui.common.PageHeader;
import ui.common.RoundedPanel;
import ui.common.RtlBoxLayout;
import ui.common.Theme;
import ui.support.NewTicketDialog;
import ui.support.SupportUi;
import ui.support.TicketThread;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.List;

/**
 * Student "Support": the student's help requests to the support team (also those sent from the
 * assistant), "+ Nouvelle demande", and the conversation of the chosen request with a box to answer.
 */
public class MySupportScreen extends JPanel {
    private final User student;
    private final SupportDao dao = new SupportDao();
    private final JPanel list = new JPanel();
    private final JPanel detail = new JPanel(new BorderLayout());
    private Integer selected;                                 // the request whose conversation is shown

    public MySupportScreen(User student) {
        this.student = student;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        JPanel head = new JPanel(new BorderLayout(16, 0));
        head.setOpaque(false);
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.add(new PageHeader(I18n.t("Espace étudiant / Support"), I18n.t("Support"),
                I18n.t("Un problème de compte, de réservation ou de justificatif ? L'équipe support vous répond ici.")), BorderLayout.CENTER);
        JButton create = Buttons.primary(I18n.t("+ Nouvelle demande"));
        create.addActionListener(e -> NewTicketDialog.show(this, student, "", null, null, id -> {
            selected = id;
            load();
        }));
        JPanel end = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 18));
        end.setOpaque(false);
        end.add(create);
        head.add(end, BorderLayout.LINE_END);
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, head.getPreferredSize().height));
        add(head);
        add(Box.createVerticalStrut(24));

        list.setOpaque(false);
        list.setLayout(new RtlBoxLayout(list, BoxLayout.Y_AXIS));
        list.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(list);
        add(Box.createVerticalStrut(24));
        detail.setOpaque(false);
        detail.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(detail);
        add(Box.createVerticalGlue());
        load();
    }

    private void load() {
        new SwingWorker<List<Ticket>, Void>() {
            @Override protected List<Ticket> doInBackground() throws Exception { return dao.forStudent(student.id()); }
            @Override protected void done() {
                list.removeAll();
                detail.removeAll();
                try {
                    List<Ticket> tickets = get();
                    if (tickets.isEmpty()) {
                        list.add(EmptyState.card("support", I18n.t("Aucune demande pour le moment"),
                                I18n.t("Vous pouvez aussi écrire à Maw3idi : s'il ne trouve pas, il transmet au support avec « Parler au support »."))); 
                    }
                    if (selected == null && !tickets.isEmpty()) selected = tickets.get(0).id();
                    for (Ticket t : tickets) {
                        list.add(row(t));
                        list.add(Box.createVerticalStrut(8));
                        if (selected != null && t.id() == selected) {
                            detail.add(conversation(t), BorderLayout.CENTER);
                        }
                    }
                } catch (Exception ex) {
                    ex.printStackTrace();
                    list.add(SupportUi.wrapLabel(I18n.t("Impossible de charger vos demandes. Vérifiez la connexion à la base de données."), 640));
                }
                revalidate();
                repaint();
            }
        }.execute();
    }

    private JComponent row(Ticket t) {
        boolean on = selected != null && t.id() == selected;
        RoundedPanel card = new RoundedPanel(14, on ? Theme.PEACH : Theme.SURFACE, on ? Theme.WARM_BORDER : Theme.BORDER);
        card.setLayout(new BorderLayout(14, 0));
        card.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new RtlBoxLayout(text, BoxLayout.Y_AXIS));
        JLabel title = new JLabel(t.reference() + "  " + t.subject());
        title.setFont(Theme.font(Font.BOLD, 14));
        title.setForeground(Theme.DARK);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel meta = new JLabel(t.category().label() + "  ·  " + NotificationCenter.when(t.updatedAt())
                + (t.fromAssistant() ? "  ·  " + I18n.t("via Maw3idi") : ""));
        meta.setFont(Theme.font(Font.PLAIN, 12));
        meta.setForeground(Theme.MUTED);
        meta.setAlignmentX(Component.LEFT_ALIGNMENT);
        text.add(title);
        text.add(Box.createVerticalStrut(2));
        text.add(meta);
        card.add(text, BorderLayout.CENTER);
        JPanel chip = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 6));
        chip.setOpaque(false);
        chip.add(SupportUi.chip(t.status()));
        card.add(chip, BorderLayout.LINE_END);
        Runnable pick = () -> {
            selected = t.id();
            load();
        };
        card.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { pick.run(); }
        });
        A11y.keyboardClick(card, pick);
        card.getAccessibleContext().setAccessibleName(t.reference() + " " + t.subject() + ", " + t.status().label());
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    /** "J'autorise le support à consulter mon compte": given or withdrawn at any time while the request is open. */
    private JComponent consentSwitch(Ticket t) {
        javax.swing.JCheckBox box = new javax.swing.JCheckBox(I18n.t("J'autorise le support à consulter mon compte (lecture seule) pour cette demande"), t.consent());
        box.setFont(Theme.font(Font.PLAIN, 13));
        box.setOpaque(false);
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        box.addActionListener(e -> {
            boolean on = box.isSelected();
            box.setEnabled(false);
            new SwingWorker<Void, Void>() {
                @Override protected Void doInBackground() throws Exception {
                    dao.setConsent(t.id(), student, on);
                    return null;
                }
                @Override protected void done() {
                    box.setEnabled(true);
                    try {
                        get();
                    } catch (Exception ex) {
                        ex.printStackTrace();
                        box.setSelected(!on);
                    }
                }
            }.execute();
        });
        return box;
    }

    private JComponent conversation(Ticket t) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        JLabel h = new JLabel(I18n.f("Conversation {0}", t.reference()));
        h.setFont(Theme.font(Font.BOLD, 18));
        h.setForeground(Theme.DARK);
        h.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(h);
        p.add(Box.createVerticalStrut(8));
        if (t.status().open()) p.add(consentSwitch(t));
        p.add(Box.createVerticalStrut(12));
        p.add(new TicketThread(student, t, this::load));
        return p;
    }
}
