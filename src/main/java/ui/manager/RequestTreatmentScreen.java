package ui.manager;

import dao.RequestDao;
import model.Request;
import model.RequestStatus;
import ui.common.ApptParts;
import ui.common.AvatarView;
import ui.common.Buttons;
import ui.common.I18n;
import ui.common.RequestStatusCell;
import ui.common.RoundedPanel;
import ui.common.RtlBoxLayout;
import ui.common.Theme;
import ui.common.WrapPanel;
import ui.common.WrapText;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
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
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.time.format.DateTimeFormatter;

/**
 * Manager page "Traitement d'une demande", laid out like a conversation: the student's message, the
 * service's answer (or the box to write it, with ready-made sentences), and on the side who wrote,
 * where the request stands (a three-step track) and its reference.
 */
public class RequestTreatmentScreen extends JPanel {
    private static final int MAX = 2000;
    private static DateTimeFormatter DATE_LONG() { return I18n.date("d MMMM yyyy 'à' HH:mm"); }

    private final RequestDao dao = new RequestDao();
    private final Integer serviceId;
    private final Runnable onBack;
    private Request request;

    private final JPanel body = new JPanel(new BorderLayout(20, 0));
    private final JTextArea reply = new JTextArea(5, 40);
    private final JLabel message = new JLabel(" ");

    public RequestTreatmentScreen(Request request, Integer serviceId, Runnable onBack) {
        this.request = request;
        this.serviceId = serviceId;
        this.onBack = onBack;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(26, 40, 24, 40));

        body.setOpaque(false);
        body.setAlignmentX(Component.LEFT_ALIGNMENT);
        render();
    }

    // =====================================================================
    // Page content
    // =====================================================================
    private void render() {
        removeAll();
        Request r = request;
        boolean open = r.status() == RequestStatus.NEW || r.status() == RequestStatus.IN_REVIEW;

        // back link
        JButton back = new JButton(I18n.t("Retour aux demandes"));
        back.setIcon(new javax.swing.Icon() {          // a drawn chevron pointing back (every font, both directions)
            @Override public int getIconWidth() { return 10; }
            @Override public int getIconHeight() { return 12; }
            @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.PRIMARY_TEXT);
                g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                boolean rtl = !c.getComponentOrientation().isLeftToRight();
                int a = rtl ? x + 3 : x + 7, b = rtl ? x + 7 : x + 3;
                g2.drawLine(a, y + 1, b, y + 6);
                g2.drawLine(b, y + 6, a, y + 11);
                g2.dispose();
            }
        });
        back.setIconTextGap(8);
        back.setFont(Theme.font(Font.BOLD, 13));
        back.setForeground(Theme.PRIMARY_TEXT);
        back.setContentAreaFilled(false);
        back.setBorderPainted(false);
        back.setFocusPainted(false);
        back.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 0));
        back.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        back.setAlignmentX(Component.LEFT_ALIGNMENT);
        back.addActionListener(e -> onBack.run());
        add(back);
        add(Box.createVerticalStrut(12));

        // title: the subject, with the reference and the status beside it
        JPanel tags = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        tags.setOpaque(false);
        tags.setAlignmentX(Component.LEFT_ALIGNMENT);
        tags.add(new ApptParts.Pill(r.status().label(), RequestStatusCell.foreground(r.status())));
        tags.add(Box.createHorizontalStrut(10));
        tags.add(label(String.format(I18n.t("Demande #DEM-%03d"), r.id()), Theme.font(Font.BOLD, 13), Theme.MUTED));
        tags.setMaximumSize(new Dimension(Integer.MAX_VALUE, tags.getPreferredSize().height));
        add(tags);
        add(Box.createVerticalStrut(8));
        WrapText title = new WrapText(r.subject(), Theme.font(Font.BOLD, 30), Theme.DARK, 700);
        add(title);
        add(Box.createVerticalStrut(4));
        add(label(I18n.f("Reçue le {0} · {1}", r.createdAt().format(DATE_LONG()), ApptParts.relative(r.createdAt().toLocalDate())),
                Theme.font(Font.PLAIN, 14), Theme.MUTED));
        add(Box.createVerticalStrut(22));

        body.removeAll();
        body.add(conversation(r, open), BorderLayout.CENTER);
        JComponent side = side(r);
        body.add(side, BorderLayout.LINE_END);
        add(body);
        add(Box.createVerticalStrut(8));

        message.setFont(Theme.font(Font.PLAIN, 13));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(message);

        applyComponentOrientation(I18n.orientation());
        revalidate();
        repaint();
    }

    /** The exchange: the student's message, then the answer (sent, or being written). */
    private JComponent conversation(Request r, boolean open) {
        RoundedPanel card = new RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new RtlBoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(24, 26, 24, 26));

        card.add(label(I18n.t("Échange"), Theme.font(Font.BOLD, 17), Theme.DARK));
        card.add(Box.createVerticalStrut(16));
        card.add(bubble(r.studentId(), r.studentName(), r.createdAt().format(DATE_LONG()), r.message(), false));

        if (r.response() != null && !r.response().isBlank() && !open) {
            card.add(Box.createVerticalStrut(14));
            card.add(bubble(0, I18n.t("Votre réponse"), r.status().label(), r.response(), true));
            card.add(Box.createVerticalStrut(18));
            RoundedPanel done = new RoundedPanel(12, r.status() == RequestStatus.ACCEPTED ? Theme.SUCCESS_BG : Theme.ERROR_BG, null);
            done.setLayout(new BorderLayout(10, 0));
            done.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
            done.setAlignmentX(Component.LEFT_ALIGNMENT);
            Color c = r.status() == RequestStatus.ACCEPTED ? Theme.SUCCESS : Theme.ERROR;
            ApptParts.Glyph g = new ApptParts.Glyph(ApptParts.Glyph.CHECK);
            g.color = c;
            done.add(new JLabel(g), BorderLayout.LINE_START);
            done.add(new WrapText(r.status() == RequestStatus.ACCEPTED
                    ? I18n.t("Demande traitée : l'étudiant a reçu votre réponse. Aucune action n'est nécessaire.")
                    : I18n.t("Demande refusée : l'étudiant a reçu votre réponse. Aucune action n'est nécessaire."),
                    Theme.font(Font.BOLD, 13), c, 500), BorderLayout.CENTER);
            done.setMaximumSize(new Dimension(Integer.MAX_VALUE, done.getPreferredSize().height));
            card.add(done);
        } else if (open) {
            card.add(Box.createVerticalStrut(22));
            card.add(composer(r));
        }
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(card, BorderLayout.NORTH);
        return holder;
    }

    /** One message: avatar, who and when, and the text in a rounded bubble (the service's is tinted). */
    private static JComponent bubble(int userId, String who, String when, String text, boolean service) {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel av = new JPanel(new BorderLayout());
        av.setOpaque(false);
        av.add(service ? new AvatarView(0, "USTO", 36, Theme.PRIMARY, Color.WHITE) : new AvatarView(userId, who, 36), BorderLayout.NORTH);
        row.add(av, BorderLayout.LINE_START);
        JPanel col = new JPanel();
        col.setOpaque(false);
        col.setLayout(new RtlBoxLayout(col, BoxLayout.Y_AXIS));
        JPanel line = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        line.setOpaque(false);
        line.setAlignmentX(Component.LEFT_ALIGNMENT);
        line.add(label(who, Theme.font(Font.BOLD, 14), Theme.DARK));
        line.add(Box.createHorizontalStrut(8));
        line.add(label(when, Theme.font(Font.PLAIN, 12), Theme.MUTED));
        line.setMaximumSize(new Dimension(Integer.MAX_VALUE, line.getPreferredSize().height));
        col.add(line);
        col.add(Box.createVerticalStrut(6));
        RoundedPanel b = new RoundedPanel(14, service ? Theme.PEACH : Theme.SOFT, null);
        b.setLayout(new BorderLayout());
        b.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.add(new WrapText(text == null || text.isBlank() ? "—" : text, Theme.font(Font.PLAIN, 15), Theme.DARK, 520), BorderLayout.CENTER);
        col.add(b);
        row.add(col, BorderLayout.CENTER);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        return row;
    }

    /** The answer box: ready-made sentences, the text, a counter and the three decisions. */
    private JComponent composer(Request r) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(label(I18n.t("Votre réponse à l'étudiant"), Theme.font(Font.BOLD, 14), Theme.DARK));
        p.add(Box.createVerticalStrut(8));

        WrapPanel quick = new WrapPanel(6, 4);
        quick.setAlignmentX(Component.LEFT_ALIGNMENT);
        for (String s : new String[]{
                "Votre document est prêt : passez le retirer au guichet avec votre carte d'étudiant.",
                "Nous avons bien reçu votre demande, elle est en cours de traitement.",
                "Il manque une pièce à votre dossier : merci de passer au service."}) {
            String text = I18n.t(s);
            JButton chip = new JButton(text.length() > 38 ? text.substring(0, 36).strip() + "…" : text);
            chip.setToolTipText(text);
            chip.setFont(Theme.font(Font.PLAIN, 12));
            chip.setForeground(Theme.PRIMARY_TEXT);
            chip.putClientProperty("FlatLaf.style", "arc: 999; borderWidth: 1; focusWidth: 0");
            chip.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            chip.getAccessibleContext().setAccessibleName(I18n.t("Insérer : ") + text);
            chip.addActionListener(e -> {
                String now = reply.getText().strip();
                reply.setText(now.isEmpty() ? text : now + "\n" + text);
                reply.requestFocusInWindow();
            });
            quick.add(chip);
        }
        p.add(quick);
        p.add(Box.createVerticalStrut(8));

        reply.setLineWrap(true);
        reply.setWrapStyleWord(true);
        reply.setFont(Theme.BODY);
        reply.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        reply.putClientProperty("JTextArea.placeholderText", I18n.t("Écrivez votre réponse : l'étudiant la recevra dans ses notifications…"));
        reply.getAccessibleContext().setAccessibleName(I18n.t("Votre réponse à l'étudiant"));
        reply.setText(r.response() == null ? "" : r.response());
        reply.setCaretPosition(0);
        JScrollPane scroll = new JScrollPane(reply);
        scroll.putClientProperty("FlatLaf.style", "arc: 12");
        scroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        scroll.setPreferredSize(new Dimension(100, 130));
        scroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 130));
        p.add(scroll);
        p.add(Box.createVerticalStrut(4));
        JLabel counter = label("‎" + reply.getText().length() + " / " + MAX + "‎", Theme.font(Font.PLAIN, 12), Theme.MUTED);
        JPanel counterRow = new JPanel(new BorderLayout());
        counterRow.setOpaque(false);
        counterRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        counterRow.add(new WrapText(I18n.t("Accepter ou refuser envoie la réponse à l'étudiant et clôt la demande."),
                Theme.font(Font.PLAIN, 12), Theme.MUTED, 400), BorderLayout.CENTER);
        counter.setBorder(BorderFactory.createEmptyBorder(0, 8, 0, 4));
        counterRow.add(counter, BorderLayout.LINE_END);
        counterRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        p.add(counterRow);
        reply.getDocument().addDocumentListener(new DocumentListener() {
            private void count() {
                int n = reply.getDocument().getLength();
                counter.setText("‎" + n + " / " + MAX + "‎");
                counter.setForeground(n > MAX ? Theme.ERROR : Theme.MUTED);
            }
            @Override public void insertUpdate(DocumentEvent e) { count(); }
            @Override public void removeUpdate(DocumentEvent e) { count(); }
            @Override public void changedUpdate(DocumentEvent e) { count(); }
        });
        p.add(Box.createVerticalStrut(16));

        JButton accept = Buttons.primary(I18n.t("Accepter et répondre"));
        JButton refuse = Buttons.secondary(I18n.t("Refuser"));
        refuse.setForeground(Theme.ERROR);
        JButton review = Buttons.secondary(I18n.t("Mettre en examen"));
        review.setVisible(r.status() == RequestStatus.NEW);
        for (JButton b : new JButton[]{accept, refuse, review}) b.setPreferredSize(new Dimension(b.getPreferredSize().width + 12, 44));
        accept.addActionListener(e -> save(RequestStatus.ACCEPTED));
        refuse.addActionListener(e -> save(RequestStatus.REJECTED));
        review.addActionListener(e -> save(RequestStatus.IN_REVIEW));
        WrapPanel actions = new WrapPanel(10, 0);
        actions.setAlignmentX(Component.LEFT_ALIGNMENT);
        ((FlowLayout) actions.getLayout()).setHgap(10);
        actions.add(accept);
        actions.add(refuse);
        actions.add(review);
        p.add(actions);
        return p;
    }

    /** The side column: the student, the track of the request, its details. */
    private JComponent side(Request r) {
        JPanel col = new JPanel() {         // 300 px wide, as tall as its cards
            @Override public Dimension getPreferredSize() { return new Dimension(300, super.getPreferredSize().height); }
        };
        col.setOpaque(false);
        col.setLayout(new RtlBoxLayout(col, BoxLayout.Y_AXIS));

        RoundedPanel who = sideCard(I18n.t("Étudiant"));
        JPanel person = new JPanel(new BorderLayout(12, 0));
        person.setOpaque(false);
        person.setAlignmentX(Component.LEFT_ALIGNMENT);
        person.add(new AvatarView(r.studentId(), r.studentName(), 48), BorderLayout.LINE_START);
        JPanel names = new JPanel();
        names.setOpaque(false);
        names.setLayout(new RtlBoxLayout(names, BoxLayout.Y_AXIS));
        names.add(Box.createVerticalGlue());
        names.add(new WrapText(r.studentName(), Theme.font(Font.BOLD, 15), Theme.DARK, 180));
        names.add(label(I18n.t("Étudiant"), Theme.font(Font.PLAIN, 12), Theme.MUTED));
        names.add(Box.createVerticalGlue());
        person.add(names, BorderLayout.CENTER);
        person.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        who.add(person);
        fit(who);
        col.add(who);
        col.add(Box.createVerticalStrut(14));

        RoundedPanel track = sideCard(I18n.t("Suivi"));
        boolean reviewed = r.status() != RequestStatus.NEW;
        boolean decided = r.status() == RequestStatus.ACCEPTED || r.status() == RequestStatus.REJECTED;
        track.add(step(I18n.t("Reçue"), r.createdAt().format(I18n.date("dd/MM/yyyy HH:mm")), true, Theme.SUCCESS, false));
        track.add(step(I18n.t("En cours d'examen"), reviewed ? I18n.t("Le service l'a lue") : I18n.t("Pas encore"), reviewed, Theme.SUCCESS, false));
        String decision = r.status() == RequestStatus.REJECTED ? I18n.t("Refusée") : r.status() == RequestStatus.ACCEPTED ? I18n.t("Acceptée") : I18n.t("Décision");
        track.add(step(decision, decided ? I18n.t("Réponse envoyée") : I18n.t("En attente de votre réponse"), decided,
                r.status() == RequestStatus.REJECTED ? Theme.ERROR : Theme.SUCCESS, true));
        fit(track);
        col.add(track);
        col.add(Box.createVerticalStrut(14));

        RoundedPanel info = sideCard(I18n.t("Détails"));
        info.add(fact(I18n.t("Référence"), String.format("DEM-%03d", r.id())));
        info.add(fact(I18n.t("Service"), I18n.data(r.serviceName())));
        info.add(fact(I18n.t("Reçue le"), r.createdAt().format(I18n.date("d MMMM yyyy"))));
        fit(info);
        col.add(info);
        return col;
    }

    private static RoundedPanel sideCard(String title) {
        RoundedPanel c = new RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        c.setLayout(new RtlBoxLayout(c, BoxLayout.Y_AXIS));
        c.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));
        c.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.add(label(title.toUpperCase(I18n.locale()), Theme.font(Font.BOLD, 11), Theme.MUTED));
        c.add(Box.createVerticalStrut(12));
        return c;
    }

    private static void fit(JComponent c) {
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
    }

    /** One step of the track: a dot (filled when done), a line down to the next one, a name and a note. */
    private static JComponent step(String name, String note, boolean done, Color color, boolean last) {
        JPanel row = new JPanel(new BorderLayout(12, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        JComponent dot = new JComponent() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int cx = getWidth() / 2;
                if (!last) {
                    g2.setColor(Theme.BORDER);
                    g2.setStroke(new BasicStroke(2f));
                    g2.drawLine(cx, 22, cx, getHeight());
                }
                if (done) {
                    g2.setColor(color);
                    g2.fillOval(cx - 9, 2, 18, 18);
                    g2.setColor(Color.WHITE);
                    g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g2.drawLine(cx - 4, 11, cx - 1, 14);
                    g2.drawLine(cx - 1, 14, cx + 4, 8);
                } else {
                    g2.setColor(Theme.SURFACE);
                    g2.fillOval(cx - 9, 2, 18, 18);
                    g2.setColor(Theme.FIELD_BORDER);
                    g2.setStroke(new BasicStroke(2f));
                    g2.drawOval(cx - 8, 3, 16, 16);
                }
                g2.dispose();
            }
        };
        dot.setPreferredSize(new Dimension(22, 10));
        row.add(dot, BorderLayout.LINE_START);
        JPanel words = new JPanel();
        words.setOpaque(false);
        words.setLayout(new RtlBoxLayout(words, BoxLayout.Y_AXIS));
        words.add(label(name, Theme.font(Font.BOLD, 14), done ? Theme.DARK : Theme.MUTED));
        words.add(Box.createVerticalStrut(2));
        words.add(new WrapText(note, Theme.font(Font.PLAIN, 12), Theme.MUTED, 200));   // wraps, never clipped
        words.add(Box.createVerticalStrut(last ? 0 : 16));
        row.add(words, BorderLayout.CENTER);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    /** A name in grey, its value under it: long service names simply wrap. */
    private static JComponent fact(String name, String value) {
        JPanel row = new JPanel();
        row.setOpaque(false);
        row.setLayout(new RtlBoxLayout(row, BoxLayout.Y_AXIS));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setBorder(BorderFactory.createEmptyBorder(0, 0, 10, 0));
        row.add(label(name, Theme.font(Font.PLAIN, 12), Theme.MUTED));
        row.add(Box.createVerticalStrut(2));
        row.add(new WrapText(value, Theme.font(Font.BOLD, 14), Theme.DARK, 240));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        return row;
    }

    // =====================================================================
    // Save
    // =====================================================================
    /** Accepting or refusing needs an answer for the student. */
    private void save(RequestStatus newStatus) {
        final String text = reply.getText().trim();
        boolean answer = newStatus == RequestStatus.ACCEPTED || newStatus == RequestStatus.REJECTED;
        if (answer && text.isEmpty()) {
            setMessage(I18n.t("Écrivez d'abord une réponse à l'étudiant."), true);
            reply.requestFocusInWindow();
            return;
        }
        if (text.length() > MAX) {
            setMessage(I18n.t("La réponse est trop longue (2000 caractères maximum)."), true);
            return;
        }
        if (answer) {
            String verb = newStatus == RequestStatus.ACCEPTED ? I18n.t("Marquer cette demande comme traitée (acceptée)") : I18n.t("Refuser cette demande");
            if (JOptionPane.showConfirmDialog(this, verb + " ?", I18n.t("Confirmation"),
                    JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        }
        final int id = request.id();
        new SwingWorker<Request, Void>() {
            @Override protected Request doInBackground() throws Exception {
                dao.respond(id, serviceId, newStatus, text.isEmpty() ? null : text);
                for (Request r : dao.findByService(serviceId)) if (r.id() == id) return r;
                return null;
            }
            @Override protected void done() {
                try {
                    Request fresh = get();
                    if (fresh != null) request = fresh;
                    render();
                    setMessage(I18n.t("Demande : ") + newStatus.label().toLowerCase(I18n.locale()) + ".", false);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("La mise à jour a échoué."), true);
                }
            }
        }.execute();
    }

    private void setMessage(String text, boolean error) {
        message.setText(text);
        message.setForeground(error ? Theme.ERROR : Theme.SUCCESS);
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}
