package ui.support;

import dao.AppointmentDao;
import dao.SupportDao;
import dao.SupportDao.Activity;
import dao.SupportDao.ActivityKind;
import dao.SupportDao.StudentFile;
import model.Appointment;
import model.Ticket;
import model.User;
import ui.common.A11y;
import ui.common.AvatarView;
import ui.common.Buttons;
import ui.common.I18n;
import ui.common.NotificationCenter;
import ui.common.NotificationText;
import ui.common.Receipt;
import ui.common.ReceiptCheck;
import ui.common.RoundedPanel;
import ui.common.RtlBoxLayout;
import ui.common.StatusChip;
import ui.common.TableStyle;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Consumer;

/**
 * A student's file, for support: who they are and the state of their account, the quick actions
 * (temporary password, unlock, verify a receipt), their appointments (read only; the receipt can be
 * opened or sent again), their help requests and their latest notifications.
 *
 * Support only reads the appointments: changing them stays with the services.
 */
public class StudentFileScreen extends JPanel {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private record Loaded(StudentFile file, List<Appointment> appointments, List<Ticket> tickets, List<Activity> activity,
                          Ticket consent) {}

    private final User member;
    private final int studentId;
    private final Runnable back;
    private final Consumer<Ticket> openTicket;
    private final SupportDao dao = new SupportDao();
    private final JLabel message = SupportUi.label(" ", Theme.font(Font.PLAIN, 13), Theme.MUTED);
    private ActivityKind shownKind;                       // timeline filter (null: everything)

    public StudentFileScreen(User member, int studentId, Runnable back, Consumer<Ticket> openTicket) {
        this.member = member;
        this.studentId = studentId;
        this.back = back;
        this.openTicket = openTicket;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(28, 40, 24, 40));
        add(crumb());
        add(SupportUi.label(I18n.t("Chargement…"), Theme.font(Font.PLAIN, 14), Theme.MUTED));
        load();
    }

    private JButton crumb() {
        JButton b = new JButton((I18n.rtl() ? "" : "← ") + I18n.t("Dossiers étudiants"));
        b.setFont(Theme.font(Font.PLAIN, 12));
        b.setForeground(Theme.ACCENT);
        b.setContentAreaFilled(false);
        b.setBorderPainted(false);
        b.setBorder(BorderFactory.createEmptyBorder());
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.addActionListener(e -> back.run());
        return b;
    }

    private void load() {
        new SwingWorker<Loaded, Void>() {
            @Override protected Loaded doInBackground() throws Exception {
                StudentFile f = dao.student(studentId);
                if (f == null) return null;
                return new Loaded(f, new AppointmentDao().findByStudent(studentId), dao.forStudent(studentId),
                        dao.activity(studentId, 60), dao.consentingTicket(studentId));
            }
            @Override protected void done() {
                try {
                    Loaded l = get();
                    if (l == null) show(SupportUi.label(I18n.t("Cet étudiant n'existe plus."), Theme.BODY, Theme.MUTED));
                    else build(l);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    show(SupportUi.label(I18n.t("Impossible de charger le dossier. Vérifiez la connexion à la base de données."),
                            Theme.BODY, Theme.ERROR));
                }
            }
        }.execute();
    }

    private void show(JComponent only) {
        removeAll();
        add(crumb());
        add(Box.createVerticalStrut(12));
        add(only);
        revalidate();
        repaint();
    }

    private void build(Loaded l) {
        String kept = message.getText();
        java.awt.Color keptColor = message.getForeground();
        removeAll();
        StudentFile s = l.file();
        add(crumb());
        add(Box.createVerticalStrut(10));
        add(header(s));
        add(Box.createVerticalStrut(20));
        add(identity(s));
        add(Box.createVerticalStrut(16));
        add(quickActions(s, l.consent()));
        message.setText(kept);
        message.setForeground(keptColor);
        add(Box.createVerticalStrut(6));
        add(message);
        add(Box.createVerticalStrut(18));
        add(title(I18n.t("Rendez-vous"), I18n.t("Pour un étudiant qui appelle ou vient au guichet : prendre, déplacer ou annuler un rendez-vous à sa demande. L'étudiant est prévenu.")));
        add(Box.createVerticalStrut(10));
        add(appointments(s, l.appointments()));
        add(Box.createVerticalStrut(22));
        add(title(I18n.t("Demandes d'aide"), null));
        add(Box.createVerticalStrut(8));
        add(tickets(l.tickets()));
        add(Box.createVerticalStrut(22));
        add(title(I18n.t("Activité du compte"), I18n.t("Connexions, mots de passe erronés, rendez-vous, notifications reçues et demandes : la cause d'un problème se voit souvent ici.")));
        add(Box.createVerticalStrut(10));
        add(activity(l.activity()));
        add(Box.createVerticalGlue());
        revalidate();
        repaint();
    }

    private JComponent header(StudentFile s) {
        JPanel p = new JPanel(new BorderLayout(16, 0));
        p.setOpaque(false);
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(new AvatarView(s.id(), s.fullName(), 64).withRing(), BorderLayout.LINE_START);
        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new RtlBoxLayout(text, BoxLayout.Y_AXIS));
        text.add(SupportUi.label(s.fullName(), Theme.font(Font.BOLD, 26), Theme.DARK));
        text.add(Box.createVerticalStrut(6));
        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        chips.setOpaque(false);
        chips.setAlignmentX(Component.LEFT_ALIGNMENT);
        chips.add(stateChip(s));
        text.add(chips);
        p.add(text, BorderLayout.CENTER);
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
        return p;
    }

    private static StatusChip stateChip(StudentFile s) {
        String label = StudentSearchScreen.accountState(s);
        if (!s.active() || s.locked()) return new StatusChip(label, Theme.ERROR_BG, Theme.ERROR);
        if (s.mustChangePassword()) return new StatusChip(label, Theme.WARNING_BG, Theme.WARNING);
        return new StatusChip(label, Theme.SUCCESS_BG, Theme.SUCCESS);
    }

    private JComponent identity(StudentFile s) {
        RoundedPanel card = card();
        card.setLayout(new GridLayout(2, 3, 20, 12));
        card.add(fact(I18n.t("E-mail"), s.email()));
        card.add(fact(I18n.t("Matricule"), s.studentNumber()));
        card.add(fact(I18n.t("Téléphone"), s.phone()));
        card.add(fact(I18n.t("Faculté"), s.faculty() == null ? null : I18n.data(s.faculty())));
        card.add(fact(I18n.t("Niveau"), s.studyLevel() == null ? null : I18n.data(s.studyLevel())));
        String state = StudentSearchScreen.accountState(s);
        if (s.locked()) state += " " + I18n.f("jusqu'à {0}", s.lockedUntil().format(TIME));
        card.add(fact(I18n.t("État du compte"), state));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    private JComponent quickActions(StudentFile s, Ticket consent) {
        RoundedPanel card = card();
        card.setLayout(new RtlBoxLayout(card, BoxLayout.Y_AXIS));
        card.add(SupportUi.label(I18n.t("Actions rapides"), Theme.font(Font.BOLD, 15), Theme.DARK));
        card.add(Box.createVerticalStrut(4));
        card.add(SupportUi.label(I18n.t("Chaque action est inscrite au journal d'audit."), Theme.font(Font.PLAIN, 12), Theme.MUTED));
        card.add(Box.createVerticalStrut(12));
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        JButton reset = SupportUi.button(I18n.t("Donner un mot de passe temporaire"), false);
        reset.addActionListener(e -> resetPassword(s, reset));
        JButton unlock = SupportUi.button(I18n.t("Débloquer le compte"), false);
        unlock.setEnabled(s.locked());
        unlock.setToolTipText(s.locked() ? null : I18n.t("Le compte n'est pas bloqué."));
        unlock.addActionListener(e -> unlock(s, unlock));
        JButton verify = SupportUi.button(I18n.t("Vérifier un justificatif"), false);
        verify.addActionListener(e -> ReceiptCheck.show(this, null));
        // "Voir comme l'étudiant": only with the student's consent on an open request
        JButton view = SupportUi.button(I18n.t("Voir comme l'étudiant"), consent != null);
        view.setEnabled(consent != null);
        view.setToolTipText(consent != null ? I18n.f("Autorisé par l'étudiant sur la demande {0}.", consent.reference())
                : I18n.t("L'étudiant ne l'a pas autorisé sur une demande ouverte."));
        view.addActionListener(e -> {
            StudentViewWindow.open(this, member, s.id(), s.fullName());
            javax.swing.Timer later = new javax.swing.Timer(1200, ev -> load());     // the visit appears in the activity
            later.setRepeats(false);
            later.start();
        });
        row.add(view);
        row.add(Box.createHorizontalStrut(8));
        row.add(reset);
        row.add(Box.createHorizontalStrut(8));
        row.add(unlock);
        row.add(Box.createHorizontalStrut(8));
        row.add(verify);
        card.add(row);
        card.add(Box.createVerticalStrut(8));
        card.add(SupportUi.label(consent != null
                ? I18n.f("Consultation du compte autorisée par l'étudiant (demande {0}) : lecture seule, l'étudiant est prévenu.", consent.reference())
                : I18n.t("Consultation du compte : l'étudiant doit d'abord l'autoriser sur une demande d'aide ouverte."),
                Theme.font(Font.PLAIN, 12), consent != null ? Theme.SUCCESS : Theme.MUTED));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    private JComponent appointments(StudentFile s, List<Appointment> list) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        JButton book = SupportUi.button(I18n.t("Prendre un rendez-vous pour l'étudiant"), true);
        book.setEnabled(s.active());
        book.setToolTipText(s.active() ? null : I18n.t("Le compte est désactivé."));
        book.addActionListener(e -> BookForDialog.show(this, member, s.id(), s.fullName(), null, done -> {
            say(done, false);
            load();
        }));
        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        top.setOpaque(false);
        top.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(book);
        top.setMaximumSize(new Dimension(Integer.MAX_VALUE, top.getPreferredSize().height));
        p.add(top);
        p.add(Box.createVerticalStrut(10));
        if (list.isEmpty()) {
            p.add(SupportUi.label(I18n.t("Aucun rendez-vous."), Theme.BODY, Theme.MUTED));
            return p;
        }
        DefaultTableModel model = new DefaultTableModel(new String[]{I18n.t("Référence"), I18n.t("Service"), I18n.t("Date"),
                I18n.t("Heure"), I18n.t("Statut")}, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        for (Appointment a : list) {
            model.addRow(new Object[]{a.reference(), I18n.data(a.serviceName()), a.date().format(DAY), a.startTime().format(TIME), a.status()});
        }
        JTable table = new JTable(model);
        TableStyle.apply(table);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        for (int c = 0; c < 4; c++) table.getColumnModel().getColumn(c).setCellRenderer(new TableStyle.TextCell(c == 0));
        table.getColumnModel().getColumn(4).setCellRenderer(new TableStyle.StatusCell());
        int[] widths = {130, 280, 120, 90, 160};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        A11y.tableKeys(table, I18n.t("Rendez-vous de l'étudiant"), null, null);
        p.add(TableStyle.flowCard(table));
        p.add(Box.createVerticalStrut(10));

        JButton pdf = SupportUi.button(I18n.t("Ouvrir le justificatif (PDF)"), false);
        JButton resend = SupportUi.button(I18n.t("Renvoyer le justificatif à l'étudiant"), false);
        JButton move = SupportUi.button(I18n.t("Déplacer"), false);
        JButton cancel = SupportUi.button(I18n.t("Annuler le rendez-vous"), false);
        cancel.setForeground(Theme.ERROR);
        pdf.setEnabled(false);
        resend.setEnabled(false);
        move.setEnabled(false);
        cancel.setEnabled(false);
        String upcomingOnly = I18n.t("Seul un rendez-vous à venir (en attente ou confirmé) peut être modifié.");
        table.getSelectionModel().addListSelectionListener(e -> {
            int r = table.getSelectedRow();
            boolean any = r >= 0;
            pdf.setEnabled(any);
            resend.setEnabled(any);
            boolean upcoming = any && upcoming(list.get(r));
            move.setEnabled(upcoming);
            cancel.setEnabled(upcoming);
            move.setToolTipText(any && !upcoming ? upcomingOnly : null);
            cancel.setToolTipText(any && !upcoming ? upcomingOnly : null);
        });
        move.addActionListener(e -> {
            int r = table.getSelectedRow();
            if (r < 0) return;
            BookForDialog.show(this, member, s.id(), s.fullName(), list.get(r), done -> {
                say(done, false);
                load();
            });
        });
        cancel.addActionListener(e -> {
            int r = table.getSelectedRow();
            if (r < 0) return;
            Appointment a = list.get(r);
            String q = I18n.f("Annuler le rendez-vous {0} ({1}, {2} à {3}) à la demande de l'étudiant ?\nL'étudiant et le service sont prévenus.",
                    a.reference(), I18n.data(a.serviceName()), a.date().format(DAY), a.startTime().format(TIME));
            if (JOptionPane.showConfirmDialog(this, q, I18n.t("Annuler le rendez-vous"), JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE) != JOptionPane.YES_OPTION) return;
            run(cancel, () -> dao.cancelFor(member, a.id()),
                    I18n.f("Rendez-vous {0} annulé : l'étudiant et le service sont prévenus.", a.reference()));
        });
        pdf.addActionListener(e -> {
            int r = table.getSelectedRow();
            if (r >= 0) Receipt.open(list.get(r).id(), member, this);
        });
        resend.addActionListener(e -> {
            int r = table.getSelectedRow();
            if (r < 0) return;
            Appointment a = list.get(r);
            run(resend, () -> dao.resendReceipt(a.id(), member),
                    I18n.f("Justificatif {0} renvoyé : l'étudiant le retrouve dans ses notifications.", a.reference()));
        });
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(pdf);
        row.add(Box.createHorizontalStrut(8));
        row.add(resend);
        row.add(Box.createHorizontalStrut(8));
        row.add(move);
        row.add(Box.createHorizontalStrut(8));
        row.add(cancel);
        row.add(Box.createHorizontalStrut(12));
        row.add(SupportUi.label(I18n.t("Choisissez d'abord un rendez-vous."), Theme.font(Font.PLAIN, 12), Theme.MUTED));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        p.add(row);
        return p;
    }

    private JComponent tickets(List<Ticket> list) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        if (list.isEmpty()) {
            p.add(SupportUi.label(I18n.t("Aucune demande d'aide."), Theme.BODY, Theme.MUTED));
            return p;
        }
        for (Ticket t : list) {
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEADING, 10, 4));
            row.setOpaque(false);
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            JButton open = new JButton(t.reference() + "  " + t.subject());
            open.setFont(Theme.font(Font.BOLD, 13));
            open.setForeground(Theme.PRIMARY_TEXT);
            open.setContentAreaFilled(false);
            open.setBorderPainted(false);
            open.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            open.addActionListener(e -> openTicket.accept(t));
            row.add(open);
            row.add(SupportUi.chip(t.status()));
            row.add(SupportUi.label(NotificationCenter.when(t.updatedAt()), Theme.font(Font.PLAIN, 12), Theme.MUTED));
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
            p.add(row);
        }
        return p;
    }

    /** The timeline: a summary of the worrying signs of the last 7 days, filter chips, then one line per event. */
    private JComponent activity(List<Activity> all) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);

        java.time.LocalDateTime week = java.time.LocalDateTime.now().minusDays(7);
        long failed = all.stream().filter(a -> a.when().isAfter(week) && a.text().equals("Mot de passe erroné")).count();
        long locks = all.stream().filter(a -> a.when().isAfter(week) && a.text().startsWith("Compte bloqué")).count();
        long missed = all.stream().filter(a -> a.kind() == ActivityKind.APPOINTMENT && a.warning()).count();
        if (failed + locks > 0 || missed > 0) {
            RoundedPanel sum = new RoundedPanel(12, Theme.WARNING_BG, null);
            sum.setLayout(new RtlBoxLayout(sum, BoxLayout.Y_AXIS));
            sum.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
            sum.setAlignmentX(Component.LEFT_ALIGNMENT);
            if (failed + locks > 0) {
                sum.add(SupportUi.label(I18n.f("7 derniers jours : {0} mot(s) de passe erroné(s), {1} blocage(s) du compte.", failed, locks),
                        Theme.font(Font.BOLD, 13), Theme.WARNING));
            }
            if (missed > 0) {
                sum.add(SupportUi.label(I18n.f("{0} rendez-vous annulé(s) ou manqué(s).", missed), Theme.font(Font.BOLD, 13), Theme.WARNING));
            }
            sum.setMaximumSize(new Dimension(Integer.MAX_VALUE, sum.getPreferredSize().height));
            p.add(sum);
            p.add(Box.createVerticalStrut(10));
        }

        JPanel chips = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        chips.setOpaque(false);
        chips.setAlignmentX(Component.LEFT_ALIGNMENT);
        RoundedPanel lines = card();
        lines.setLayout(new RtlBoxLayout(lines, BoxLayout.Y_AXIS));
        Runnable[] fill = new Runnable[1];
        javax.swing.ButtonGroup group = new javax.swing.ButtonGroup();
        Object[][] filters = {{null, I18n.t("Tout")}, {ActivityKind.ACCOUNT, I18n.t("Compte")}, {ActivityKind.APPOINTMENT, I18n.t("Rendez-vous")},
                {ActivityKind.NOTIFICATION, I18n.t("Notifications")}, {ActivityKind.SUPPORT, I18n.t("Demandes")}};
        for (Object[] f : filters) {
            ActivityKind k = (ActivityKind) f[0];
            javax.swing.JToggleButton b = new javax.swing.JToggleButton((String) f[1], k == shownKind);
            b.setFont(Theme.font(Font.BOLD, 12));
            b.setFocusPainted(false);
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            b.addActionListener(e -> {
                shownKind = k;
                fill[0].run();
            });
            group.add(b);
            chips.add(b);
            chips.add(Box.createHorizontalStrut(6));
        }
        chips.setMaximumSize(new Dimension(Integer.MAX_VALUE, chips.getPreferredSize().height));
        p.add(chips);
        p.add(Box.createVerticalStrut(8));

        DateTimeFormatter when = DateTimeFormatter.ofPattern("dd/MM HH:mm");
        fill[0] = () -> {
            lines.removeAll();
            int shown = 0;
            for (Activity a : all) {
                if (shownKind != null && a.kind() != shownKind) continue;
                if (shown++ == 25) break;
                lines.add(activityLine(a, when));
                lines.add(Box.createVerticalStrut(6));
            }
            if (shown == 0) lines.add(SupportUi.label(I18n.t("Rien pour le moment."), Theme.BODY, Theme.MUTED));
            lines.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
            lines.revalidate();
            lines.repaint();
            p.revalidate();
        };
        fill[0].run();
        p.add(lines);
        return p;
    }

    private static JComponent activityLine(Activity a, DateTimeFormatter when) {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel time = SupportUi.label(a.when().format(when), Theme.font(Font.PLAIN, 12), Theme.MUTED);
        time.setPreferredSize(new Dimension(84, time.getPreferredSize().height));
        String kind = switch (a.kind()) {
            case ACCOUNT -> I18n.t("Compte");
            case APPOINTMENT -> I18n.t("Rendez-vous");
            case NOTIFICATION -> I18n.t("Notification");
            case SUPPORT -> I18n.t("Demande");
        };
        StatusChip chip = a.warning() ? new StatusChip(kind, Theme.ERROR_BG, Theme.ERROR) : new StatusChip(kind, Theme.SOFT, Theme.PRIMARY_TEXT);
        JPanel start = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        start.setOpaque(false);
        start.add(time);
        start.add(chip);
        String text;
        if (a.storedSentence()) {
            text = NotificationText.translate(a.text());
        } else {
            Object[] args = new Object[a.args().length];
            for (int i = 0; i < args.length; i++) {
                Object v = a.args()[i];
                args[i] = v instanceof java.time.LocalDate d ? d.format(DAY)
                        : v instanceof java.time.LocalTime t ? t.format(TIME)
                        : v instanceof model.AppointmentStatus st ? st.label()
                        : v instanceof String str ? I18n.data(str) : v;
            }
            text = I18n.f(a.text(), args);
        }
        if (a.actor() != null) text += "  ·  " + I18n.f("par {0}", a.actor());
        JLabel body = SupportUi.label(SupportUi.wrap(text, 560), Theme.font(a.warning() ? Font.BOLD : Font.PLAIN, 13),
                a.warning() ? Theme.ERROR : Theme.DARK);
        row.add(start, BorderLayout.LINE_START);
        row.add(body, BorderLayout.CENTER);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    // ---------- actions ----------
    private void resetPassword(StudentFile s, JButton b) {
        int ok = JOptionPane.showConfirmDialog(this,
                "<html><div style='width:320px'>" + I18n.f("Donner un mot de passe temporaire à {0} ? Son mot de passe actuel ne marchera plus.",
                        SupportUi.escape(s.fullName())) + "</div></html>",
                I18n.t("Mot de passe temporaire"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
        if (ok != JOptionPane.OK_OPTION) return;
        b.setEnabled(false);
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws Exception { return dao.resetStudentPassword(s.id(), member); }
            @Override protected void done() {
                b.setEnabled(true);
                try {
                    String temp = get();
                    if (temp == null) throw new IllegalStateException();
                    showTemporary(s, temp);
                    say(I18n.f("Mot de passe de {0} réinitialisé.", s.fullName()), false);
                    load();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    say(I18n.t("La réinitialisation a échoué."), true);
                }
            }
        }.execute();
    }

    /** The temporary password, once, with a button to copy it. */
    private void showTemporary(StudentFile s, String temp) {
        JPanel p = new JPanel();
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.add(SupportUi.label("<html><div" + I18n.htmlAlign() + " style='width:300px'>"
                + I18n.f("Communiquez ce mot de passe temporaire à {0}. Il ne sera plus affiché : à sa prochaine connexion, la personne devra choisir le sien.",
                SupportUi.escape(s.fullName())) + "</div></html>", Theme.font(Font.PLAIN, 13), Theme.DARK));
        p.add(Box.createVerticalStrut(12));
        JTextField field = new JTextField(temp);
        field.setEditable(false);
        field.setFont(new Font(Font.MONOSPACED, Font.BOLD, 20));
        field.setHorizontalAlignment(JTextField.CENTER);
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        field.setPreferredSize(new Dimension(320, 46));
        field.getAccessibleContext().setAccessibleName(I18n.t("Mot de passe temporaire"));
        p.add(field);
        p.add(Box.createVerticalStrut(8));
        JButton copy = Buttons.secondary(I18n.t("Copier"));
        copy.addActionListener(e -> {
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(temp), null);
            copy.setText(I18n.t("Copié"));
        });
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(copy);
        p.add(row);
        JOptionPane.showMessageDialog(this, p, I18n.t("Mot de passe temporaire"), JOptionPane.INFORMATION_MESSAGE);
    }

    private void unlock(StudentFile s, JButton b) {
        run(b, () -> {
            if (!dao.unlockStudent(s.id(), member)) throw new IllegalStateException();
        }, I18n.f("Le compte de {0} est débloqué.", s.fullName()));
    }

    private interface Job { void run() throws Exception; }

    private void run(JButton b, Job job, String done) {
        b.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                job.run();
                return null;
            }
            @Override protected void done() {
                b.setEnabled(true);
                try {
                    get();
                    say(done, false);
                    load();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    say(I18n.t("L'action n'a pas pu être enregistrée."), true);
                }
            }
        }.execute();
    }

    private static boolean upcoming(Appointment a) {
        return (a.status() == model.AppointmentStatus.PENDING || a.status() == model.AppointmentStatus.CONFIRMED)
                && !a.date().isBefore(java.time.LocalDate.now());
    }

    private void say(String text, boolean error) {
        message.setForeground(error ? Theme.ERROR : Theme.SUCCESS);
        message.setText(text);
    }

    // ---------- pieces ----------
    private static RoundedPanel card() {
        RoundedPanel c = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
        c.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        return c;
    }

    private static JComponent fact(String name, String value) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.add(SupportUi.label(name, Theme.font(Font.PLAIN, 12), Theme.MUTED));
        p.add(SupportUi.label(value == null || value.isBlank() ? "—" : value, Theme.font(Font.BOLD, 13), Theme.DARK));
        return p;
    }

    private static JComponent title(String text, String note) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(SupportUi.label(text, Theme.font(Font.BOLD, 18), Theme.DARK));
        if (note != null) p.add(SupportUi.label(note, Theme.font(Font.PLAIN, 12), Theme.MUTED));
        p.setMaximumSize(new Dimension(Integer.MAX_VALUE, p.getPreferredSize().height));
        return p;
    }
}
