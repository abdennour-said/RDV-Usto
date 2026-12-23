package ui.student;

import java.awt.event.MouseEvent;
import java.awt.event.MouseAdapter;
import ui.common.Feedback;
import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.RequestDao;
import dao.ServiceDao;
import model.Request;
import model.RequestStatus;
import model.Service;
import model.Faq;
import dao.FaqDao;
import model.User;
import ui.common.Buttons;
import ui.common.FitPanel;
import ui.common.PageHeader;
import ui.common.RoundedPanel;
import ui.common.ServiceIcon;
import ui.common.StatusChip;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.JToggleButton;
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
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Student page "Aide et demandes", laid out like a messaging inbox.
 * Left: "+ Nouvelle demande" and the student's requests as cards (service icon, subject, status, date).
 * Right: the selected request as a conversation (the student's message on the right, the service's answer
 * on the left, with the steps Envoyée → En examen → Réponse above), or the composer for a new request.
 */
public class HelpScreen extends JPanel {
    private static final int MAX_SUBJECT = 120;
    private static final int MAX_MESSAGE = 2000;
    private static final DateTimeFormatter DAY = I18n.date("dd/MM");
    private static DateTimeFormatter WHEN() { return I18n.date("d MMMM yyyy 'à' HH:mm"); }

    private final User user;
    private final RequestDao requestDao = new RequestDao();
    private final ServiceDao serviceDao = new ServiceDao();

    private List<Request> requests = new ArrayList<>();
    private List<Service> services = new ArrayList<>();
    private Integer selectedId;                         // the request shown on the right (null = composer)

    private final JPanel listBox = new FitPanel(null);

    // Questions fréquentes
    private final FaqDao faqDao = new FaqDao();
    private List<Faq> faqs = new ArrayList<>();
    private final JPanel views = new FitPanel(new BorderLayout());    // the FAQ view or the inbox
    private JComponent inboxView;
    private JComponent faqView;
    private final Tab tabFaq = new Tab(I18n.t("Questions fréquentes"));
    private final Tab tabRequests = new Tab(I18n.t("Mes demandes"));
    private final JPanel faqList = new FitPanel(null);
    private final JPanel faqFilters = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
    private final JTextField faqSearch = new JTextField();
    private Integer faqService;                          // service filter (null = all)
    private Integer composerPreset;                      // service chosen in advance from "Écrire au service"
    private final JPanel rightPane = new JPanel(new BorderLayout());
    private final JLabel listNote = new JLabel(" ");

    public HelpScreen(User user) {
        this.user = user;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        add(new PageHeader(I18n.t("Espace étudiant / Aide"), I18n.t("Aide et demandes"),
                I18n.t("Trouvez une réponse tout de suite, ou écrivez au service concerné.")));
        add(Box.createVerticalStrut(20));
        add(tabs());
        add(Box.createVerticalStrut(20));

        JPanel body = new FitPanel(new GridBagLayout());
        body.setAlignmentX(Component.LEFT_ALIGNMENT);
        GridBagConstraints g = new GridBagConstraints();
        g.gridx = 0;
        g.weightx = 0.36;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.NORTH;
        g.insets = new Insets(0, 0, 0, 20);
        body.add(column(listColumn(), 36), g);
        g = new GridBagConstraints();
        g.gridx = 1;
        g.weightx = 0.64;
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.NORTH;
        rightPane.setOpaque(false);
        body.add(column(rightPane, 64), g);
        inboxView = body;
        faqView = faqView();
        views.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(views);
        add(Box.createVerticalGlue());
        showTab(true);

        loadServices();
        loadFaqs();
        reload(null);
    }

    /** Lets GridBagLayout split the width by the weights while the height follows the content. */
    private static JComponent column(JComponent content, int width) {
        JPanel p = new JPanel(new BorderLayout()) {
            @Override public Dimension getPreferredSize() { return new Dimension(width, content.getPreferredSize().height); }
        };
        p.setOpaque(false);
        p.add(content, BorderLayout.CENTER);
        return p;
    }

    // =====================================================================
    // Left: the list of requests
    // =====================================================================
    private JComponent listColumn() {
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new RtlBoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(18, 16, 18, 16));

        JPanel head = new FitPanel(new BorderLayout());
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.add(label(I18n.t("Mes demandes"), Theme.font(Font.BOLD, 17), Theme.DARK), BorderLayout.LINE_START);
        card.add(head);
        card.add(Box.createVerticalStrut(12));

        JButton compose = Buttons.primary(I18n.t("+  Nouvelle demande"));
        compose.setAlignmentX(Component.LEFT_ALIGNMENT);
        compose.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        compose.setPreferredSize(new Dimension(100, 44));
        compose.addActionListener(e -> showComposer());
        card.add(compose);
        card.add(Box.createVerticalStrut(14));

        listBox.setLayout(new RtlBoxLayout(listBox, BoxLayout.Y_AXIS));
        listBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(listBox);
        listNote.setFont(Theme.font(Font.PLAIN, 13));
        listNote.setForeground(Theme.MUTED);
        listNote.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(listNote);
        return card;
    }

    private void fillList() {
        listBox.removeAll();
        ButtonGroup group = new ButtonGroup();
        for (Request r : requests) {
            RequestCard c = new RequestCard(r);
            c.setSelected(selectedId != null && selectedId == r.id());
            c.addActionListener(e -> showConversation(r));
            group.add(c);
            listBox.add(c);
            listBox.add(Box.createVerticalStrut(8));
        }
        listNote.setText(requests.isEmpty() ? I18n.t("Aucune demande pour le moment.") : " ");
        listBox.revalidate();
        listBox.repaint();
    }

    /** One request in the list: icon tile, subject, service, status chip and date. A real toggle button. */
    private static final class RequestCard extends JToggleButton {
        RequestCard(Request r) {
            setLayout(new BorderLayout(12, 0));
            setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getAccessibleContext().setAccessibleName(r.subject() + ", " + r.serviceName() + ", " + statusText(r.status()));

            add(iconTile(ServiceIcon.forService(r.serviceId(), r.serviceName(), 20, null), 40), BorderLayout.LINE_START);
            JPanel texts = new JPanel();
            texts.setOpaque(false);
            texts.setLayout(new RtlBoxLayout(texts, BoxLayout.Y_AXIS));
            JLabel subject = label(r.subject(), Theme.font(Font.BOLD, 14), Theme.DARK);
            texts.add(subject);
            texts.add(Box.createVerticalStrut(3));
            texts.add(label(I18n.data(r.serviceName()) + "  ·  " + r.createdAt().format(DAY), Theme.font(Font.PLAIN, 12), Theme.MUTED));
            texts.add(Box.createVerticalStrut(6));
            JPanel chip = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            chip.setOpaque(false);
            chip.setAlignmentX(Component.LEFT_ALIGNMENT);
            chip.add(statusChip(r.status()));
            texts.add(chip);
            add(texts, BorderLayout.CENTER);

            getModel().addChangeListener(e -> repaint());
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
        }

        @Override public Dimension getPreferredSize() { return getLayout().preferredLayoutSize(this); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        @Override public Dimension getMinimumSize() { return new Dimension(0, getPreferredSize().height); }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean on = isSelected();
            g2.setColor(on ? Theme.PEACH : getModel().isRollover() ? Theme.HOVER : Theme.SURFACE);
            g2.fillRoundRect(0, 0, w - 1, h - 1, 14, 14);
            g2.setColor(isFocusOwner() ? Theme.ACCENT : on ? Theme.WARM_BORDER : Theme.BORDER);
            g2.setStroke(new BasicStroke(isFocusOwner() ? 2f : 1f));
            g2.drawRoundRect(1, 1, w - 3, h - 3, 14, 14);
            if (on) {                                    // accent bar, like the side menu
                g2.setColor(Theme.PRIMARY);
                g2.fillRoundRect(0, 12, 4, h - 24, 4, 4);
            }
            g2.dispose();
        }
    }

    // =====================================================================
    // Right: one conversation
    // =====================================================================
    private void showConversation(Request r) {
        selectedId = r.id();
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new RtlBoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(22, 26, 24, 26));

        JPanel head = new FitPanel(new BorderLayout(14, 0));
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.add(iconTile(ServiceIcon.forService(r.serviceId(), r.serviceName(), 24, null), 48), BorderLayout.LINE_START);
        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new RtlBoxLayout(titles, BoxLayout.Y_AXIS));
        titles.add(label(r.subject(), Theme.font(Font.BOLD, 20), Theme.DARK));
        titles.add(Box.createVerticalStrut(4));
        titles.add(label(r.serviceName() + I18n.t("  ·  envoyée le ") + r.createdAt().format(WHEN()), Theme.font(Font.PLAIN, 13), Theme.MUTED));
        head.add(titles, BorderLayout.CENTER);
        card.add(head);
        card.add(Box.createVerticalStrut(20));

        card.add(new Steps(r.status()));
        card.add(Box.createVerticalStrut(22));
        JPanel rule = new FitPanel(null) {
            @Override protected void paintComponent(Graphics g) {
                g.setColor(Theme.BORDER);
                g.fillRect(0, 0, getWidth(), 1);
            }
            @Override public Dimension getPreferredSize() { return new Dimension(10, 1); }
        };
        rule.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(rule);
        card.add(Box.createVerticalStrut(20));

        // the student's message, on the right
        card.add(bubble(r.message(), I18n.t("Vous  ·  ") + r.createdAt().format(WHEN()), true));
        card.add(Box.createVerticalStrut(16));
        // the service's answer, on the left, or a note while waiting
        if (r.response() != null && !r.response().isBlank()) {
            card.add(bubble(r.response(), I18n.t("Service ") + r.serviceName(), false));
        } else {
            JLabel waiting = label(r.status() == RequestStatus.IN_REVIEW
                            ? I18n.t("Le service examine votre demande. Vous recevrez une notification dès sa réponse.")
                            : I18n.t("Le service n'a pas encore répondu. Vous recevrez une notification dès sa réponse."),
                    Theme.font(Font.ITALIC, 13), Theme.MUTED);
            card.add(waiting);
        }

        setRight(card);
        fillList();                                      // moves the selection highlight
    }

    /**
     * A chat bubble. Mine: on the right, primary colour, white text. Theirs: on the left, quiet fill.
     * The text wraps at about 60 % of the conversation's width.
     */
    private JComponent bubble(String text, String caption, boolean mine) {
        JPanel row = new FitPanel(new BorderLayout());
        row.setAlignmentX(Component.LEFT_ALIGNMENT);

        RoundedPanel b = new RoundedPanel(18, mine ? Theme.PRIMARY : Theme.SOFT, mine ? null : Theme.BORDER);
        b.setLayout(new BorderLayout());
        b.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        // Swing reads an HTML width as points: 300 pt ≈ 400 px on screen
        JLabel body = new JLabel("<html><div" + I18n.htmlAlign() + " style='width:300px'>"
                + escape(text).replace("\n", "<br>") + "</div></html>");
        body.setFont(Theme.font(Font.PLAIN, 14));
        body.setForeground(mine ? Color.WHITE : Theme.DARK);
        b.add(body, BorderLayout.CENTER);
        // a short message makes a narrow bubble; a long one wraps
        int natural = new JLabel(text).getPreferredSize().width;
        if (natural < 380 && !text.contains("\n")) body.setText(escape(text));

        JPanel stack = new JPanel();
        stack.setOpaque(false);
        stack.setLayout(new RtlBoxLayout(stack, BoxLayout.Y_AXIS));
        b.setAlignmentX(mine ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT);
        stack.add(b);
        stack.add(Box.createVerticalStrut(5));
        JLabel cap = new JLabel(caption);
        cap.setFont(Theme.font(Font.PLAIN, 11));
        cap.setForeground(Theme.MUTED);
        cap.setAlignmentX(mine ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT);
        stack.add(cap);
        row.add(stack, mine ? BorderLayout.LINE_END : BorderLayout.LINE_START);
        b.getAccessibleContext().setAccessibleName((mine ? I18n.t("Votre message : ") : I18n.t("Réponse du service : ")) + text);
        return row;
    }

    /** Envoyée ── En examen ── Réponse: done steps filled, the last one green (accepted) or red (refused). */
    private static final class Steps extends JComponent {
        private final RequestStatus status;

        Steps(RequestStatus status) {
            this.status = status;
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setPreferredSize(new Dimension(300, 46));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int reached = switch (status) {
                case NEW -> 0;
                case IN_REVIEW -> 1;
                default -> 2;
            };
            String last = status == RequestStatus.ACCEPTED ? I18n.t("Acceptée") : status == RequestStatus.REJECTED ? I18n.t("Refusée") : I18n.t("Réponse");
            Color lastColor = status == RequestStatus.REJECTED ? Theme.ERROR : Theme.SUCCESS;
            String[] names = {I18n.t("Envoyée"), I18n.t("En examen"), last};
            int w = getWidth(), d = 16, y = 6;
            int[] xs = {d / 2 + 1, w / 2, w - d / 2 - 1};
            g2.setStroke(new BasicStroke(2f));
            for (int i = 0; i < 2; i++) {
                g2.setColor(i < reached ? Theme.PRIMARY : Theme.BORDER);
                g2.drawLine(xs[i] + d / 2 + 4, y + d / 2, xs[i + 1] - d / 2 - 4, y + d / 2);
            }
            g2.setFont(Theme.font(Font.PLAIN, 12));
            FontMetrics fm = g2.getFontMetrics();
            for (int i = 0; i < 3; i++) {
                boolean done = i <= reached;
                Color c = i == 2 && reached == 2 ? lastColor : Theme.PRIMARY;
                if (done) {
                    g2.setColor(c);
                    g2.fillOval(xs[i] - d / 2, y, d, d);
                } else {
                    g2.setColor(Theme.BORDER);
                    g2.drawOval(xs[i] - d / 2, y, d, d);
                }
                g2.setFont(Theme.font(done ? Font.BOLD : Font.PLAIN, 12));
                fm = g2.getFontMetrics();
                g2.setColor(done ? (i == 2 && reached == 2 ? lastColor : Theme.DARK) : Theme.MUTED);
                int tx = i == 0 ? 0 : i == 2 ? w - fm.stringWidth(names[i]) : xs[i] - fm.stringWidth(names[i]) / 2;
                g2.drawString(names[i], tx, y + d + 18);
            }
            g2.dispose();
        }
    }

    // =====================================================================
    // Right: the composer
    // =====================================================================
    private void showComposer() {
        selectedId = null;
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new RtlBoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(22, 26, 24, 26));
        card.add(label(I18n.t("Nouvelle demande"), Theme.font(Font.BOLD, 20), Theme.DARK));
        card.add(Box.createVerticalStrut(4));
        card.add(label(I18n.t("Vos informations viennent de votre compte : inutile de les saisir à nouveau."),
                Theme.font(Font.PLAIN, 13), Theme.MUTED));
        card.add(Box.createVerticalStrut(20));

        // 1. the service, as icon tiles
        card.add(label(I18n.t("À quel service écrivez-vous ? *"), Theme.font(Font.BOLD, 13), Theme.DARK));
        card.add(Box.createVerticalStrut(8));
        JPanel tiles = new JPanel(new GridLayout(0, 2, 10, 10));
        tiles.setOpaque(false);
        tiles.setAlignmentX(Component.LEFT_ALIGNMENT);
        ButtonGroup serviceGroup = new ButtonGroup();
        List<ServiceTile> serviceTiles = new ArrayList<>();
        JPanel suggestions = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        JTextField subject = new JTextField();
        JPanel helpBox = new FitPanel(null);              // published answers that match the subject
        helpBox.setLayout(new RtlBoxLayout(helpBox, BoxLayout.Y_AXIS));
        helpBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        Runnable refreshHelp = () -> {
            Service chosen = null;
            for (ServiceTile t : serviceTiles) if (t.isSelected()) chosen = t.service;
            fillMatchingAnswers(helpBox, chosen, subject.getText());
        };
        for (Service s : services) {
            ServiceTile t = new ServiceTile(s);
            t.addActionListener(e -> {
                fillSuggestions(suggestions, s, subject);
                refreshHelp.run();
            });
            serviceGroup.add(t);
            serviceTiles.add(t);
            tiles.add(t);
        }
        tiles.setMaximumSize(new Dimension(Integer.MAX_VALUE, tiles.getPreferredSize().height));
        card.add(tiles);
        card.add(Box.createVerticalStrut(18));

        // 2. the subject, with one-click suggestions for the chosen service
        card.add(label(I18n.t("Objet *"), Theme.font(Font.BOLD, 13), Theme.DARK));
        card.add(Box.createVerticalStrut(8));
        subject.putClientProperty("JTextField.placeholderText", I18n.t("Ex. Attestation de scolarité"));
        subject.putClientProperty("JTextField.padding", new Insets(0, 14, 0, 14));
        subject.setFont(Theme.BODY);
        subject.setBackground(Theme.CREAM);
        subject.setAlignmentX(Component.LEFT_ALIGNMENT);
        subject.setPreferredSize(new Dimension(100, 42));
        subject.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        subject.getAccessibleContext().setAccessibleName(I18n.t("Objet"));
        card.add(subject);
        card.add(Box.createVerticalStrut(8));
        suggestions.setOpaque(false);
        suggestions.setAlignmentX(Component.LEFT_ALIGNMENT);
        suggestions.add(label(I18n.t("Choisissez d'abord un service pour voir des suggestions."), Theme.font(Font.PLAIN, 12), Theme.MUTED));
        card.add(suggestions);
        card.add(Box.createVerticalStrut(10));
        card.add(helpBox);
        card.add(Box.createVerticalStrut(8));
        subject.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { refreshHelp.run(); }
            @Override public void removeUpdate(DocumentEvent e) { refreshHelp.run(); }
            @Override public void changedUpdate(DocumentEvent e) { refreshHelp.run(); }
        });

        // 3. the message, with a counter
        card.add(label(I18n.t("Message *"), Theme.font(Font.BOLD, 13), Theme.DARK));
        card.add(Box.createVerticalStrut(8));
        JTextArea message = new JTextArea(6, 20);
        message.setLineWrap(true);
        message.setWrapStyleWord(true);
        message.setFont(Theme.BODY);
        message.setForeground(Theme.DARK);
        message.setBackground(Theme.CREAM);
        message.setBorder(BorderFactory.createEmptyBorder(10, 14, 10, 14));
        message.getAccessibleContext().setAccessibleName(I18n.t("Message"));
        RoundedPanel area = new RoundedPanel(12, Theme.CREAM, Theme.BORDER);
        area.setLayout(new BorderLayout());
        area.setBorder(BorderFactory.createEmptyBorder(2, 2, 2, 2));
        area.add(message, BorderLayout.CENTER);
        area.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(area);
        card.add(Box.createVerticalStrut(6));
        JPanel countRow = new FitPanel(new BorderLayout());
        countRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        countRow.add(label(I18n.t("Expliquez votre situation : le service vous répondra ici."), Theme.font(Font.PLAIN, 12), Theme.MUTED), BorderLayout.LINE_START);
        JLabel counter = label("0 / " + MAX_MESSAGE, Theme.font(Font.PLAIN, 12), Theme.MUTED);
        countRow.add(counter, BorderLayout.LINE_END);
        card.add(countRow);
        message.getDocument().addDocumentListener(new DocumentListener() {
            void update() {
                int n = message.getText().length();
                counter.setText(n + " / " + MAX_MESSAGE);
                counter.setForeground(n > MAX_MESSAGE ? Theme.ERROR : Theme.MUTED);
            }
            @Override public void insertUpdate(DocumentEvent e) { update(); }
            @Override public void removeUpdate(DocumentEvent e) { update(); }
            @Override public void changedUpdate(DocumentEvent e) { update(); }
        });
        card.add(Box.createVerticalStrut(16));

        JLabel error = label(" ", Theme.font(Font.PLAIN, 13), Theme.ERROR);
        card.add(error);
        card.add(Box.createVerticalStrut(8));
        JButton cancel = Buttons.secondary(I18n.t("Annuler"));
        JButton send = Buttons.primary(I18n.t("Envoyer la demande"));
        for (JButton b : new JButton[]{cancel, send}) b.setPreferredSize(new Dimension(b.getPreferredSize().width, 44));
        cancel.addActionListener(e -> {
            if (requests.isEmpty()) showComposer(); else showConversation(requests.get(0));
        });
        send.addActionListener(e -> {
            Service chosen = null;
            for (ServiceTile t : serviceTiles) if (t.isSelected()) chosen = t.service;
            String subj = subject.getText().trim();
            String msg = message.getText().trim();
            String problem = null;
            if (chosen == null) problem = I18n.t("Choisissez le service à qui écrire.");
            else if (subj.isEmpty()) problem = I18n.t("Saisissez l'objet de votre demande.");
            else if (subj.length() > MAX_SUBJECT) problem = I18n.t("L'objet est trop long (") + MAX_SUBJECT + I18n.t(" caractères maximum).");
            else if (msg.isEmpty()) problem = I18n.t("Écrivez votre message.");
            else if (msg.length() > MAX_MESSAGE) problem = I18n.t("Le message est trop long (") + MAX_MESSAGE + I18n.t(" caractères maximum).");
            if (problem != null) {
                Feedback.error(error, problem, error.getParent() instanceof JComponent c ? c : null);
                return;
            }
            error.setText(" ");
            send(chosen, subj, msg, send, error);
        });
        JPanel buttons = new FitPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        buttons.add(cancel);
        buttons.add(send);
        card.add(buttons);

        setRight(card);
        fillList();
        if (composerPreset != null) {                    // came from "Écrire au service" in the FAQ
            for (ServiceTile t : serviceTiles) {
                if (t.service.id() == composerPreset) {
                    t.setSelected(true);
                    fillSuggestions(suggestions, t.service, subject);
                    refreshHelp.run();
                }
            }
            composerPreset = null;
        }
        SwingUtilities.invokeLater(() -> {
            if (!serviceTiles.isEmpty()) serviceTiles.get(0).requestFocusInWindow();
        });
    }

    /** One-click subjects for each service (the student can still type anything). */
    private static void fillSuggestions(JPanel box, Service s, JTextField subject) {
        box.removeAll();
        String[] ideas = switch (ServiceIcon.kindFor(s)) {
            case CAP -> new String[]{I18n.t("Attestation de scolarité"), I18n.t("Relevé de notes"), I18n.t("Inscription")};
            case COMPASS -> new String[]{I18n.t("Changement de filière"), I18n.t("Recherche de stage"), I18n.t("Projet professionnel")};
            case PEOPLE -> new String[]{I18n.t("Bourse"), I18n.t("Logement"), I18n.t("Associations")};
            case GLOBE -> new String[]{I18n.t("Mobilité Erasmus+"), I18n.t("Équivalence de diplôme"), I18n.t("Visa étudiant")};
            default -> new String[]{I18n.t("Renseignement"), I18n.t("Rendez-vous"), I18n.t("Réclamation")};
        };
        for (String idea : ideas) {
            JButton chip = new SuggestionChip(idea);
            chip.addActionListener(e -> {
                subject.setText(idea);
                subject.requestFocusInWindow();
            });
            box.add(chip);
            box.add(Box.createHorizontalStrut(8));
        }
        box.revalidate();
        box.repaint();
    }

    private void send(Service service, String subject, String message, JButton send, JLabel error) {
        Feedback.busy(send, true, null);
        new SwingWorker<Void, Void>() {
            @Override protected Void doInBackground() throws Exception {
                requestDao.create(user.id(), service.id(), subject, message);
                return null;
            }
            @Override protected void done() {
                Feedback.busy(send, false, null);
                try {
                    get();
                    reload(subject);                     // shows the new conversation
                } catch (Exception ex) {
                    ex.printStackTrace();
                    Feedback.error(error, I18n.t("L'envoi a échoué. Vérifiez la connexion et réessayez."), null);
                }
            }
        }.execute();
    }

    /** "Scolarité" tile of the composer: icon + name, a real toggle button. */
    private static final class ServiceTile extends JToggleButton {
        final Service service;
        private final ServiceIcon icon;

        ServiceTile(Service s) {
            this.service = s;
            this.icon = ServiceIcon.of(s, 22, null);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(160, 52));
            getAccessibleContext().setAccessibleName(I18n.t("Service ") + s.name());
            getModel().addChangeListener(e -> repaint());
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean on = isSelected();
            g2.setColor(on ? Theme.PEACH : getModel().isRollover() ? Theme.HOVER : Theme.SURFACE);
            g2.fillRoundRect(0, 0, w - 1, h - 1, 12, 12);
            g2.setColor(isFocusOwner() ? Theme.ACCENT : on ? Theme.PRIMARY : Theme.BORDER);
            g2.setStroke(new BasicStroke(on || isFocusOwner() ? 2f : 1f));
            g2.drawRoundRect(1, 1, w - 3, h - 3, 12, 12);
            boolean rtl = !getComponentOrientation().isLeftToRight();
            icon.paintIcon(this, g2, rtl ? w - 14 - 22 : 14, (h - 22) / 2);
            g2.setFont(Theme.font(on ? Font.BOLD : Font.PLAIN, 13));
            g2.setColor(Theme.DARK);
            FontMetrics fm = g2.getFontMetrics();
            String name = I18n.data(service.name());
            int max = w - 50 - 10;
            while (fm.stringWidth(name) > max && name.length() > 4) name = name.substring(0, name.length() - 2);
            if (!name.equals(I18n.data(service.name()))) name = name.trim() + "…";
            g2.drawString(name, rtl ? w - 46 - fm.stringWidth(name) : 46, Theme.baseline(fm, h));
            g2.dispose();
        }
    }

    /** "Relevé de notes" suggestion: a small pill button. */
    private static final class SuggestionChip extends JButton {
        SuggestionChip(String text) {
            super(text);
            setFont(Theme.font(Font.PLAIN, 12));
            setForeground(Theme.PRIMARY_TEXT);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(6, 12, 6, 12));
            getModel().addChangeListener(e -> repaint());
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            g2.setColor(getModel().isRollover() ? Theme.PEACH : Theme.HOVER);
            g2.fillRoundRect(0, 0, w - 1, h - 1, h, h);
            g2.setColor(isFocusOwner() ? Theme.ACCENT : Theme.WARM_BORDER);
            g2.drawRoundRect(0, 0, w - 1, h - 1, h, h);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // =====================================================================
    // Questions fréquentes
    // =====================================================================
    /** "Questions fréquentes | Mes demandes" switch at the top of the page. */
    private JComponent tabs() {
        JPanel row = new FitPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        ButtonGroup group = new ButtonGroup();
        group.add(tabFaq);
        group.add(tabRequests);
        tabFaq.addActionListener(e -> showTab(true));
        tabRequests.addActionListener(e -> showTab(false));
        row.add(tabFaq);
        row.add(Box.createHorizontalStrut(8));
        row.add(tabRequests);
        return row;
    }

    private void showTab(boolean faq) {
        (faq ? tabFaq : tabRequests).setSelected(true);
        views.removeAll();
        views.add(faq ? faqView : inboxView, BorderLayout.CENTER);
        views.revalidate();
        views.repaint();
        revalidate();
        repaint();
    }

    private JComponent faqView() {
        JPanel view = new JPanel();
        view.setOpaque(false);
        view.setLayout(new RtlBoxLayout(view, BoxLayout.Y_AXIS));

        faqSearch.putClientProperty("JTextField.placeholderText", I18n.t("Rechercher une question… (ex. attestation, bourse, stage)"));
        faqSearch.putClientProperty("JTextField.padding", new Insets(0, 16, 0, 16));
        faqSearch.setFont(Theme.BODY);
        faqSearch.setBackground(Theme.SURFACE);
        faqSearch.setAlignmentX(Component.LEFT_ALIGNMENT);
        faqSearch.setPreferredSize(new Dimension(100, 46));
        faqSearch.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        faqSearch.getAccessibleContext().setAccessibleName(I18n.t("Rechercher dans les questions fréquentes"));
        faqSearch.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { fillFaq(); }
            @Override public void removeUpdate(DocumentEvent e) { fillFaq(); }
            @Override public void changedUpdate(DocumentEvent e) { fillFaq(); }
        });
        view.add(faqSearch);
        view.add(Box.createVerticalStrut(12));
        faqFilters.setOpaque(false);
        faqFilters.setAlignmentX(Component.LEFT_ALIGNMENT);
        view.add(faqFilters);
        view.add(Box.createVerticalStrut(16));
        faqList.setLayout(new RtlBoxLayout(faqList, BoxLayout.Y_AXIS));
        faqList.setAlignmentX(Component.LEFT_ALIGNMENT);
        view.add(faqList);
        view.add(Box.createVerticalStrut(16));

        RoundedPanel more = new RoundedPanel(16, Theme.PEACH, Theme.WARM_BORDER);
        more.setLayout(new BorderLayout(16, 0));
        more.setBorder(BorderFactory.createEmptyBorder(18, 22, 18, 18));
        more.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel t = new JPanel();
        t.setOpaque(false);
        t.setLayout(new RtlBoxLayout(t, BoxLayout.Y_AXIS));
        t.add(label(I18n.t("Vous ne trouvez pas votre réponse ?"), Theme.font(Font.BOLD, 15), Theme.DARK));
        t.add(Box.createVerticalStrut(4));
        t.add(label(I18n.t("Écrivez au service : il vous répondra dans « Mes demandes »."), Theme.font(Font.PLAIN, 13), Theme.MUTED));
        more.add(t, BorderLayout.CENTER);
        JButton write = Buttons.primary(I18n.t("Écrire au service"));
        write.setPreferredSize(new Dimension(write.getPreferredSize().width, 42));
        write.addActionListener(e -> {
            composerPreset = faqService;
            showTab(false);
            showComposer();
        });
        JPanel right = new JPanel(new java.awt.GridBagLayout());
        right.setOpaque(false);
        right.add(write);
        more.add(right, BorderLayout.LINE_END);
        more.setMaximumSize(new Dimension(Integer.MAX_VALUE, more.getPreferredSize().height));
        view.add(more);
        return view;
    }

    private void loadFaqs() {
        new SwingWorker<List<Faq>, Void>() {
            @Override protected List<Faq> doInBackground() throws Exception { return faqDao.published(); }
            @Override protected void done() {
                try {
                    faqs = get();
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
                fillFilters();
                fillFaq();
            }
        }.execute();
    }

    /** "Tous" + one chip per service that has published questions. */
    private void fillFilters() {
        faqFilters.removeAll();
        ButtonGroup group = new ButtonGroup();
        Tab all = new Tab(I18n.t("Tous"), null);
        all.setSelected(faqService == null);
        all.addActionListener(e -> { faqService = null; fillFaq(); });
        group.add(all);
        faqFilters.add(all);
        java.util.LinkedHashMap<Integer, String> withFaq = new java.util.LinkedHashMap<>();
        for (Faq f : faqs) withFaq.putIfAbsent(f.serviceId(), f.serviceName());
        for (java.util.Map.Entry<Integer, String> e : withFaq.entrySet()) {
            Tab chip = new Tab(e.getValue(), ServiceIcon.forService(e.getKey(), e.getValue(), 16, null));
            chip.setSelected(e.getKey().equals(faqService));
            chip.addActionListener(ev -> { faqService = e.getKey(); fillFaq(); });
            group.add(chip);
            faqFilters.add(Box.createHorizontalStrut(8));
            faqFilters.add(chip);
        }
        faqFilters.revalidate();
        faqFilters.repaint();
    }

    /** The questions matching the search and the service filter, grouped by service. */
    private void fillFaq() {
        faqList.removeAll();
        String q = normalize(faqSearch.getText());
        int shown = 0, lastService = -1;
        for (Faq f : faqs) {
            if (faqService != null && f.serviceId() != faqService) continue;
            if (!q.isBlank() && !normalize(I18n.data(f.question()) + " " + I18n.data(f.answer()) + " " + f.question()).contains(q)) continue;
            if (f.serviceId() != lastService) {
                if (lastService != -1) faqList.add(Box.createVerticalStrut(14));
                JLabel head = label(I18n.data(f.serviceName()), Theme.font(Font.BOLD, 15), Theme.DARK);
                head.setIcon(ServiceIcon.forService(f.serviceId(), f.serviceName(), 18, null));
                head.setIconTextGap(8);
                faqList.add(head);
                faqList.add(Box.createVerticalStrut(8));
                lastService = f.serviceId();
            }
            faqList.add(new FaqItem(f, !q.isBlank() && shown == 0));
            faqList.add(Box.createVerticalStrut(8));
            shown++;
        }
        if (shown == 0) {
            faqList.add(label(faqs.isEmpty() ? I18n.t("Les services n'ont pas encore publié de questions fréquentes.")
                    : I18n.t("Aucune question ne correspond à « ") + faqSearch.getText().trim() + " ».",
                    Theme.font(Font.PLAIN, 14), Theme.MUTED));
        }
        faqList.revalidate();
        faqList.repaint();
        revalidate();
    }

    /** Under the subject of a new request: up to 3 published answers of that service that share words with it. */
    private void fillMatchingAnswers(JPanel box, Service service, String subject) {
        box.removeAll();
        if (service == null || subject.trim().length() < 3) {
            box.revalidate();
            return;
        }
        List<String> words = new ArrayList<>();
        for (String w : normalize(subject).split("[^a-z0-9]+")) if (w.length() >= 4) words.add(w);
        List<Faq> matches = new ArrayList<>();
        for (Faq f : faqs) {
            if (f.serviceId() != service.id()) continue;
            String text = normalize(I18n.data(f.question()) + " " + I18n.data(f.answer()) + " " + f.question());
            for (String w : words) if (text.contains(w)) { matches.add(f); break; }
            if (matches.size() == 3) break;
        }
        if (!matches.isEmpty()) {
            JLabel title = label(I18n.t("Ces réponses peuvent vous aider avant d'envoyer :"), Theme.font(Font.BOLD, 13), Theme.SUCCESS);
            box.add(title);
            box.add(Box.createVerticalStrut(8));
            for (Faq f : matches) {
                box.add(new FaqItem(f, false));
                box.add(Box.createVerticalStrut(6));
            }
        }
        box.revalidate();
        box.repaint();
        revalidate();
    }

    /** Lower case, no accents: "Relevé" and "releve" match. */
    private static String normalize(String s) {
        return java.text.Normalizer.normalize(s == null ? "" : s, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim();
    }

    /**
     * One question (accordion): the whole card is the target, the answer opens under a thin line.
     * Open: the chevron turns up in a tinted circle. The focus ring goes round the whole card, and
     * only when the focus came from the keyboard (a mouse click does not leave a ring behind).
     */
    private static final class FaqItem extends RoundedPanel {
        private final JPanel answerBox;
        private final QuestionButton header;
        private boolean mouse;

        FaqItem(Faq f, boolean open) {
            super(14, Theme.SURFACE, Theme.BORDER);
            setLayout(new BorderLayout());
            setAlignmentX(Component.LEFT_ALIGNMENT);
            header = new QuestionButton(I18n.data(f.question()));
            add(header, BorderLayout.NORTH);

            ui.common.WrapText answer = new ui.common.WrapText(I18n.data(f.answer()), Theme.font(Font.PLAIN, 14), Theme.MUTED, 520);
            answerBox = new JPanel(new BorderLayout());
            answerBox.setOpaque(false);
            JPanel line = new JPanel(new BorderLayout());
            line.setOpaque(false);
            line.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER),
                    BorderFactory.createEmptyBorder(12, 0, 0, 0)));
            line.add(answer, BorderLayout.CENTER);
            answerBox.add(line, BorderLayout.CENTER);
            answerBox.setBorder(BorderFactory.createEmptyBorder(0, 18, 16, 18));
            add(answerBox, BorderLayout.CENTER);

            header.addActionListener(e -> setOpen(!answerBox.isVisible()));
            MouseAdapter click = new MouseAdapter() {
                @Override public void mousePressed(MouseEvent e) { mouse = true; }
                @Override public void mouseClicked(MouseEvent e) { if (e.getSource() != header) header.doClick(0); }
                @Override public void mouseEntered(MouseEvent e) { header.getModel().setRollover(true); }
                @Override public void mouseExited(MouseEvent e) {
                    if (header.getMousePosition(true) == null) header.getModel().setRollover(false);
                }
            };
            header.addMouseListener(click);
            header.question.addMouseListener(click);
            header.question.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            header.addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { ring(); }
                @Override public void focusLost(FocusEvent e) { mouse = false; ring(); }
            });
            setOpen(open);
        }

        private void ring() {
            boolean keyboard = header.isFocusOwner() && !mouse;
            setBorderColor(keyboard ? Theme.ACCENT : Theme.BORDER);
            repaint();
        }

        private void setOpen(boolean open) {
            answerBox.setVisible(open);
            header.open = open;
            header.getAccessibleContext().setAccessibleName(header.text + (open ? I18n.t(", réponse affichée") : I18n.t(", afficher la réponse")));
            ring();
            revalidate();
            repaint();
            if (getParent() != null) getParent().revalidate();
        }

        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
    }

    /** The question line: wrapping text, and a chevron in a small circle on the ending side. */
    private static final class QuestionButton extends JButton {
        boolean open;
        final String text;
        final ui.common.WrapText question;

        QuestionButton(String text) {
            this.text = text;
            setLayout(new BorderLayout());
            question = new ui.common.WrapText(text, Theme.font(Font.BOLD, 14), Theme.DARK, 520);
            add(question, BorderLayout.CENTER);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(15, 18, 15, 58));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            getModel().addChangeListener(e -> repaint());
        }

        /** The chevron's room is on the ending side: right, or left in Arabic. */
        @Override public void setComponentOrientation(java.awt.ComponentOrientation o) {
            super.setComponentOrientation(o);
            setBorder(o.isLeftToRight() ? BorderFactory.createEmptyBorder(15, 18, 15, 58)
                                        : BorderFactory.createEmptyBorder(15, 58, 15, 18));
        }

        @Override public Dimension getPreferredSize() {
            Insets in = getInsets();
            Dimension q = question.getPreferredSize();
            return new Dimension(q.width + in.left + in.right, Math.max(q.height, 26) + in.top + in.bottom);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            if (getModel().isRollover() && !open) {
                g2.setColor(Theme.HOVER);
                g2.fillRoundRect(1, 1, w - 2, h - 2, 14, 14);
            }
            // chevron in a circle: down when closed, up (tinted) when open
            int cx = getComponentOrientation().isLeftToRight() ? w - 32 : 32, cy = getInsets().top + question.getFontMetrics(question.getFont()).getHeight() / 2;   // level with the first line
            g2.setColor(open ? Theme.PEACH : Theme.SOFT);
            g2.fillOval(cx - 13, cy - 13, 26, 26);
            g2.setColor(open ? Theme.ACCENT : Theme.MUTED);
            g2.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            if (open) { g2.drawLine(cx - 4, cy + 2, cx, cy - 2); g2.drawLine(cx, cy - 2, cx + 4, cy + 2); }
            else { g2.drawLine(cx - 4, cy - 2, cx, cy + 2); g2.drawLine(cx, cy + 2, cx + 4, cy - 2); }
            g2.dispose();
        }
    }

    /** A rounded toggle used for the page switch and the service filters. */
    private static final class Tab extends JToggleButton {
        private final ServiceIcon icon;

        Tab(String text) { this(text, null); }

        Tab(String text, ServiceIcon icon) {
            super(text);
            this.icon = icon;
            setFont(Theme.font(Font.BOLD, 13));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(9, icon == null ? 18 : 38, 9, 18));
            getModel().addChangeListener(e -> repaint());
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
        }

        /** Room for the icon on the starting side: left, or right in Arabic. */
        @Override public void setComponentOrientation(java.awt.ComponentOrientation o) {
            super.setComponentOrientation(o);
            int start = icon == null ? 18 : 38;
            setBorder(o.isLeftToRight() ? BorderFactory.createEmptyBorder(9, start, 9, 18)
                                        : BorderFactory.createEmptyBorder(9, 18, 9, start));
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean on = isSelected();
            g2.setColor(on ? Theme.PRIMARY : getModel().isRollover() ? Theme.HOVER : Theme.SURFACE);
            g2.fillRoundRect(0, 0, w - 1, h - 1, h, h);
            g2.setColor(isFocusOwner() ? Theme.ACCENT : on ? Theme.PRIMARY : Theme.BORDER);
            g2.setStroke(new BasicStroke(isFocusOwner() ? 2f : 1f));
            g2.drawRoundRect(0, 0, w - 1, h - 1, h, h);
            if (icon != null) {
                ServiceIcon painted = on ? recolor(icon) : icon;
                painted.paintIcon(this, g2, getComponentOrientation().isLeftToRight() ? 14 : w - 14 - 16, (h - 16) / 2);
            }
            g2.dispose();
            setForeground(on ? Color.WHITE : Theme.DARK);
            super.paintComponent(g);
        }

        private ServiceIcon recolor(ServiceIcon i) { return i.withColor(Color.WHITE); }
    }

    // =====================================================================
    // Data
    // =====================================================================
    private void loadServices() {
        new SwingWorker<List<Service>, Void>() {
            @Override protected List<Service> doInBackground() throws Exception { return serviceDao.findForStudent(user.id()); }
            @Override protected void done() {
                try {
                    services = get();
                    if (selectedId == null) showComposer();
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            }
        }.execute();
    }

    /** Reloads the list; {@code openSubject} = the request just sent, to show right away. */
    private void reload(String openSubject) {
        new SwingWorker<List<Request>, Void>() {
            @Override protected List<Request> doInBackground() throws Exception { return requestDao.findByStudent(user.id()); }
            @Override protected void done() {
                try {
                    requests = get();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    listNote.setText(I18n.t("Impossible de charger vos demandes."));
                    return;
                }
                Request open = null;
                if (openSubject != null) {
                    for (Request r : requests) if (r.subject().equals(openSubject)) { open = r; break; }
                } else if (selectedId != null) {
                    for (Request r : requests) if (r.id() == selectedId) { open = r; break; }
                } else if (!requests.isEmpty()) {
                    open = requests.get(0);              // the newest one
                }
                if (open != null) showConversation(open);
                else {
                    fillList();
                    if (!services.isEmpty()) showComposer();
                }
            }
        }.execute();
    }

    // =====================================================================
    // Helpers
    // =====================================================================
    private void setRight(JComponent content) {
        rightPane.removeAll();
        rightPane.add(content, BorderLayout.CENTER);
        rightPane.revalidate();
        rightPane.repaint();
        revalidate();
        repaint();
    }

    private static JComponent iconTile(ServiceIcon icon, int size) {
        JComponent t = new JComponent() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.PEACH);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                icon.paintIcon(this, g2, (getWidth() - icon.getIconWidth()) / 2, (getHeight() - icon.getIconHeight()) / 2);
                g2.dispose();
            }
        };
        Dimension d = new Dimension(size, size);
        t.setPreferredSize(d);
        t.setMinimumSize(d);
        t.setMaximumSize(d);
        JPanel holder = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        holder.setOpaque(false);
        holder.add(t);
        return holder;
    }

    private static String statusText(RequestStatus s) {
        return switch (s) {
            case NEW -> I18n.t("Envoyée");
            case IN_REVIEW -> I18n.t("En examen");
            case ACCEPTED -> I18n.t("Acceptée");
            case REJECTED -> I18n.t("Refusée");
        };
    }

    private static StatusChip statusChip(RequestStatus s) {
        return switch (s) {
            case NEW -> new StatusChip(I18n.t("Envoyée"), Theme.WARNING_BG, Theme.WARNING);
            case IN_REVIEW -> new StatusChip(I18n.t("En examen"), Theme.SOFT, Theme.PRIMARY_TEXT);
            case ACCEPTED -> new StatusChip(I18n.t("Acceptée"), Theme.SUCCESS_BG, Theme.SUCCESS);
            case REJECTED -> new StatusChip(I18n.t("Refusée"), Theme.ERROR_BG, Theme.ERROR);
        };
    }

    private static String escape(String s) {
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
