package ui.support;

import dao.SupportDao;
import model.Ticket;
import model.TicketStatus;
import model.User;
import ui.common.AvatarView;
import ui.common.I18n;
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
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.function.IntConsumer;

/**
 * One help request, for a support member: who asked and about what, its status, the buttons that move it
 * along ("Prendre en charge", "Marquer comme résolue" / "Rouvrir", "Dossier de l'étudiant"), then the
 * conversation and the reply box ({@link TicketThread}).
 */
public class TicketScreen extends JPanel {
    private final User member;
    private final Runnable back;
    private final IntConsumer openStudent;
    private final SupportDao dao = new SupportDao();
    private final JLabel message = SupportUi.label(" ", Theme.font(Font.PLAIN, 13), Theme.MUTED);

    public TicketScreen(User member, Ticket ticket, Runnable back, IntConsumer openStudent) {
        this.member = member;
        this.back = back;
        this.openStudent = openStudent;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(28, 40, 24, 40));
        build(ticket);
    }

    private void build(Ticket t) {
        removeAll();
        JButton crumb = new JButton((I18n.rtl() ? "" : "← ") + I18n.t("Demandes d'aide"));          // the arrow glyph is missing in the Arabic font
        crumb.setFont(Theme.font(Font.PLAIN, 12));
        crumb.setForeground(Theme.ACCENT);
        crumb.setContentAreaFilled(false);
        crumb.setBorderPainted(false);
        crumb.setBorder(BorderFactory.createEmptyBorder());
        crumb.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        crumb.setAlignmentX(Component.LEFT_ALIGNMENT);
        crumb.addActionListener(e -> back.run());
        add(crumb);
        add(Box.createVerticalStrut(8));
        // a short subject on one plain line (wrapped HTML is cut in the Arabic layout); a long one wraps
        String subject = t.subject().length() <= 50 ? I18n.latinInRtl(t.subject()) : SupportUi.wrap(t.subject(), 700);
        add(SupportUi.label(subject, Theme.font(Font.BOLD, t.subject().length() <= 50 ? 26 : 22), Theme.DARK));
        add(Box.createVerticalStrut(6));
        JPanel line = new JPanel(new FlowLayout(FlowLayout.LEADING, 10, 0));
        line.setOpaque(false);
        line.setAlignmentX(Component.LEFT_ALIGNMENT);
        line.add(SupportUi.label(t.reference(), Theme.font(Font.BOLD, 14), Theme.MUTED));
        line.add(SupportUi.chip(t.status()));
        if (t.fromAssistant()) line.add(SupportUi.label(I18n.t("Transmise par Maw3idi"), Theme.font(Font.PLAIN, 13), Theme.ACCENT));
        if (t.transferredService() != null) {
            line.add(SupportUi.label(I18n.f("Transférée au service {0}", I18n.data(t.transferredService())), Theme.font(Font.BOLD, 13), Theme.SUCCESS));
        }
        line.setMaximumSize(new Dimension(Integer.MAX_VALUE, line.getPreferredSize().height));
        add(line);
        add(Box.createVerticalStrut(20));
        add(infoCard(t));
        add(Box.createVerticalStrut(12));
        add(actions(t));
        add(Box.createVerticalStrut(6));
        add(message);
        add(Box.createVerticalStrut(18));
        add(new TicketThread(member, t, () -> {             // a reply: the status became "En attente de l'étudiant"
            message.setForeground(Theme.SUCCESS);
            message.setText(I18n.t("Réponse envoyée : l'étudiant est prévenu."));
            refresh(t.id());
        }));
        add(Box.createVerticalGlue());
        revalidate();
        repaint();
    }

    private JComponent infoCard(Ticket t) {
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new BorderLayout(16, 0));
        card.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(new AvatarView(t.studentId(), t.studentName(), 48), BorderLayout.LINE_START);
        JPanel facts = new JPanel(new GridLayout(3, 3, 20, 10));
        facts.setOpaque(false);
        facts.add(fact(I18n.t("Étudiant"), t.studentName()));
        facts.add(fact(I18n.t("E-mail"), t.studentEmail()));
        facts.add(fact(I18n.t("Catégorie"), t.category().label()));
        facts.add(fact(I18n.t("Créée le"), t.createdAt().format(SupportUi.DATE_TIME)));
        facts.add(fact(I18n.t("Pris en charge par"), t.assignedName() == null ? I18n.t("Personne pour l'instant") : t.assignedName()));
        facts.add(fact(I18n.t("Messages"), String.valueOf(t.messages())));
        facts.add(fact(I18n.t("Accès au compte"), t.consent() ? I18n.t("Autorisé par l'étudiant") : I18n.t("Non autorisé")));
        facts.add(fact(I18n.t("Transférée à"), t.transferredService() == null ? I18n.t("Aucun service") : I18n.data(t.transferredService())));
        card.add(facts, BorderLayout.CENTER);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    private static JComponent fact(String name, String value) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.add(SupportUi.label(name, Theme.font(Font.PLAIN, 12), Theme.MUTED));
        p.add(SupportUi.label(value == null ? "—" : value, Theme.font(Font.BOLD, 13), Theme.DARK));
        return p;
    }

    private JComponent actions(Ticket t) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        boolean mine = t.assignedTo() != null && t.assignedTo() == member.id();
        if (!mine && t.status().open()) {
            JButton take = SupportUi.button(t.assignedTo() == null ? I18n.t("Prendre en charge") : I18n.t("Reprendre la demande"), !mine);
            take.addActionListener(e -> run(take, () -> dao.take(t.id(), member), I18n.t("Vous traitez cette demande."), t.id()));
            row.add(take);
            row.add(Box.createHorizontalStrut(8));
        }
        if (t.status().open()) {
            JButton solve = SupportUi.button(I18n.t("Marquer comme résolue"), mine);
            solve.addActionListener(e -> run(solve, () -> dao.setStatus(t.id(), TicketStatus.RESOLVED, member),
                    I18n.t("Demande résolue : l'étudiant est prévenu."), t.id()));
            row.add(solve);
        } else {
            JButton reopen = SupportUi.button(I18n.t("Rouvrir"), false);
            reopen.addActionListener(e -> run(reopen, () -> dao.setStatus(t.id(), TicketStatus.IN_PROGRESS, member),
                    I18n.t("Demande rouverte."), t.id()));
            row.add(reopen);
        }
        row.add(Box.createHorizontalStrut(8));
        if (t.status().open() && t.transferredRequestId() == null) {
            JButton transfer = SupportUi.button(I18n.t("Transférer au service"), false);
            transfer.setToolTipText(I18n.t("Le problème relève d'un service (document, note, décision) : la demande lui est envoyée au nom de l'étudiant."));
            transfer.addActionListener(e -> transfer(t, transfer));
            row.add(transfer);
            row.add(Box.createHorizontalStrut(8));
        }
        JButton file = SupportUi.button(I18n.t("Dossier de l'étudiant"), false);
        file.addActionListener(e -> openStudent.accept(t.studentId()));
        row.add(file);
        row.add(Box.createHorizontalStrut(8));
        boolean allowed = t.consent() && t.status().open();
        JButton view = SupportUi.button(I18n.t("Voir comme l'étudiant"), false);
        view.setEnabled(allowed);
        view.setToolTipText(allowed ? I18n.t("Ouvre le compte de l'étudiant en lecture seule ; l'étudiant est prévenu.")
                : I18n.t("L'étudiant ne l'a pas autorisé sur cette demande."));
        view.addActionListener(e -> StudentViewWindow.open(this, member, t.studentId(), t.studentName()));
        row.add(view);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    /** "Transférer au service": choose the service and what to tell it, then send. */
    private void transfer(Ticket t, JButton b) {
        b.setEnabled(false);
        new SwingWorker<java.util.List<model.Service>, Void>() {
            @Override protected java.util.List<model.Service> doInBackground() throws Exception {
                return new dao.ServiceDao().findForStudent(t.studentId());
            }
            @Override protected void done() {
                b.setEnabled(true);
                java.util.List<model.Service> services;
                try {
                    services = get();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    message.setForeground(Theme.ERROR);
                    message.setText(I18n.t("Impossible de charger les services."));
                    return;
                }
                askTransfer(t, services);
            }
        }.execute();
    }

    private void askTransfer(Ticket t, java.util.List<model.Service> services) {
        if (services.isEmpty()) return;
        javax.swing.JComboBox<model.Service> box = new javax.swing.JComboBox<>(services.toArray(new model.Service[0]));
        box.setRenderer(new javax.swing.DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(javax.swing.JList<?> l, Object v, int i, boolean s, boolean f) {
                super.getListCellRendererComponent(l, v, i, s, f);
                if (v instanceof model.Service sv) setText(I18n.data(sv.name()));
                return this;
            }
        });
        javax.swing.JTextArea text = new javax.swing.JTextArea(5, 36);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        text.setFont(Theme.BODY);
        text.setText(t.subject());
        javax.swing.JScrollPane scroll = new javax.swing.JScrollPane(text);
        scroll.setPreferredSize(new Dimension(420, 120));
        JPanel p = new JPanel();
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.add(SupportUi.label(SupportUi.wrap(I18n.f("Une demande au nom de {0} est envoyée au service choisi. Ses responsables la traitent dans « Demandes », l'étudiant suit la réponse dans Aide › Mes demandes, et cette demande d'aide est close.",
                t.studentName()), 400), Theme.font(Font.PLAIN, 13), Theme.DARK));
        p.add(Box.createVerticalStrut(12));
        p.add(SupportUi.label(I18n.t("Service"), Theme.font(Font.BOLD, 13), Theme.DARK));
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(box);
        p.add(Box.createVerticalStrut(10));
        p.add(SupportUi.label(I18n.t("Message pour le service"), Theme.font(Font.BOLD, 13), Theme.DARK));
        scroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(scroll);
        p.applyComponentOrientation(I18n.rtl() ? java.awt.ComponentOrientation.RIGHT_TO_LEFT : java.awt.ComponentOrientation.LEFT_TO_RIGHT);
        int ok = javax.swing.JOptionPane.showConfirmDialog(this, p, I18n.t("Transférer au service"),
                javax.swing.JOptionPane.OK_CANCEL_OPTION, javax.swing.JOptionPane.PLAIN_MESSAGE);
        if (ok != javax.swing.JOptionPane.OK_OPTION) return;
        model.Service chosen = (model.Service) box.getSelectedItem();
        String note = text.getText();
        run(new JButton(), () -> dao.transfer(t.id(), member, chosen.id(), chosen.name(), note),
                I18n.f("Demande transmise au service {0} : l'étudiant est prévenu.", I18n.data(chosen.name())), t.id());
    }

    private interface Job { void run() throws Exception; }

    private void run(JButton b, Job job, String done, int ticketId) {
        b.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                job.run();
                return null;
            }
            @Override protected void done() {
                try {
                    get();
                    refresh(ticketId);
                    message.setForeground(Theme.SUCCESS);
                    message.setText(done);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    b.setEnabled(true);
                    message.setForeground(Theme.ERROR);
                    message.setText(I18n.t("L'action n'a pas pu être enregistrée."));
                }
            }
        }.execute();
    }

    /** Reads the request again (its status changed) and redraws the page, keeping the last message. */
    private void refresh(int ticketId) {
        new SwingWorker<Ticket, Void>() {
            @Override protected Ticket doInBackground() throws Exception { return dao.find(ticketId, member); }
            @Override protected void done() {
                try {
                    Ticket t = get();
                    if (t != null) {
                        String kept = message.getText();
                        java.awt.Color color = message.getForeground();
                        build(t);
                        message.setText(kept);
                        message.setForeground(color);
                    }
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            }
        }.execute();
    }
}
