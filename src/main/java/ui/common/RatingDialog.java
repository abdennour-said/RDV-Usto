package ui.common;

import model.Appointment;
import model.AppointmentStatus;
import model.Rating;
import model.User;

import javax.swing.*;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.Path2D;

/**
 * "Donner mon avis": after a finished appointment, the student gives 1 to 5 stars and an optional comment.
 * Opened from the "terminé" notification and from the appointment's details. Stars: mouse or keyboard
 * (arrows, or the keys 1 to 5). An appointment is rated once.
 */
public final class RatingDialog {
    private RatingDialog() {}

    /** Below the stars: what the chosen number means. */
    static String meaning(int stars) {
        return switch (stars) {
            case 1 -> I18n.t("Très insatisfait");
            case 2 -> I18n.t("Insatisfait");
            case 3 -> I18n.t("Correct");
            case 4 -> I18n.t("Satisfait");
            case 5 -> I18n.t("Très satisfait");
            default -> I18n.t("Choisissez de 1 à 5 étoiles.");
        };
    }

    /**
     * Loads the appointment, then opens the window (or says why it cannot be rated).
     * @param after run once the rating is saved (to refresh a list), may be null
     */
    public static void open(Component parent, User student, int appointmentId, Runnable after) {
        new SwingWorker<Object[], Void>() {
            @Override protected Object[] doInBackground() throws Exception {
                return new Object[]{new dao.AppointmentDao().findById(appointmentId), new dao.RatingDao().forAppointment(appointmentId)};
            }
            @Override protected void done() {
                try {
                    Object[] r = get();
                    Appointment a = (Appointment) r[0];
                    Rating given = (Rating) r[1];
                    if (a == null || a.studentId() != student.id()) return;
                    if (given != null) {
                        JOptionPane.showMessageDialog(parent, I18n.f("Vous avez déjà donné votre avis sur ce rendez-vous : {0}/5.", given.stars()),
                                I18n.t("Donner mon avis"), JOptionPane.INFORMATION_MESSAGE);
                    } else if (a.status() != AppointmentStatus.DONE) {
                        JOptionPane.showMessageDialog(parent, I18n.t("Seul un rendez-vous terminé peut être noté."),
                                I18n.t("Donner mon avis"), JOptionPane.INFORMATION_MESSAGE);
                    } else {
                        show(parent, student, a, after);
                    }
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
            }
        }.execute();
    }

    /** The colour that goes with a score: red for 1–2, amber for 3, green for 4–5. */
    private static Color tone(int n) {
        return n <= 0 ? Theme.MUTED : n <= 2 ? Theme.ERROR : n == 3 ? Theme.WARNING : Theme.SUCCESS;
    }

    private static Color toneBg(int n) {
        return n <= 0 ? Theme.NEUTRAL_BG : n <= 2 ? Theme.ERROR_BG : n == 3 ? Theme.WARNING_BG : Theme.SUCCESS_BG;
    }

    /** Quick tags offered under the stars, in French (translated when shown): praise, or what went wrong. */
    static String[] tagsFor(int n) {
        if (n >= 4) return new String[]{"Accueil chaleureux", "Rapide", "À l'heure", "Bien informé", "Problème réglé"};
        if (n == 3) return new String[]{"Un peu d'attente", "Explications à compléter", "Accueil correct", "Problème réglé"};
        return new String[]{"Attente trop longue", "Retard", "Mal informé", "Peu aimable", "Problème non réglé"};
    }

    static void show(Component parent, User student, Appointment a, Runnable after) {
        show(parent, student, a, after, null);
    }

    /**
     * The window: a coloured header with the service, five big stars, what the score means, quick tags,
     * an optional comment, then a thank-you inside the window. {@code onLater} runs on "Plus tard" (may be null).
     */
    static void show(Component parent, User student, Appointment a, Runnable after, Runnable onLater) {
        JDialog d = build(parent, student, a, after, onLater);
        SwingUtilities.invokeLater(() -> { for (Component c : allIn(d.getContentPane())) if (c instanceof Stars st) st.requestFocusInWindow(); });
        d.setVisible(true);
    }

    private static java.util.List<Component> allIn(Container c) {
        java.util.List<Component> out = new java.util.ArrayList<>();
        for (Component k : c.getComponents()) {
            out.add(k);
            if (k instanceof Container ck) out.addAll(allIn(ck));
        }
        return out;
    }

    /** Builds the window, ready to show (also used to render it in tests). */
    static JDialog build(Component parent, User student, Appointment a, Runnable after, Runnable onLater) {
        Window owner = parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        if (owner == null && parent instanceof Window w) owner = w;
        JDialog d = new JDialog(owner, I18n.t("Donner mon avis"), JDialog.ModalityType.APPLICATION_MODAL);
        final int width = 540;

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.SURFACE);

        // ---------- header ----------
        JPanel head = new JPanel(new BorderLayout(16, 0)) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth(), h = getHeight();
                g2.setPaint(new GradientPaint(0, 0, Theme.PRIMARY, w, h, Theme.GRADIENT_END));
                g2.fillRect(0, 0, w, h);
                g2.setColor(new Color(255, 255, 255, 22));            // two soft circles, as on the login art
                g2.fillOval(w - 150, -70, 220, 220);
                g2.fillOval(w - 60, h - 50, 120, 120);
                g2.dispose();
            }
        };
        head.setBorder(BorderFactory.createEmptyBorder(24, 28, 24, 28));
        JLabel badge = new JLabel(ServiceIcon.forName(a.serviceName(), 26, Theme.PRIMARY_TEXT)) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Color.WHITE);
                g2.fillOval(0, 0, getWidth() - 1, getHeight() - 1);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        badge.setHorizontalAlignment(JLabel.CENTER);
        badge.setPreferredSize(new Dimension(54, 54));
        JPanel badgeHolder = new JPanel(new BorderLayout());
        badgeHolder.setOpaque(false);
        badgeHolder.add(badge, BorderLayout.NORTH);
        head.add(badgeHolder, BorderLayout.LINE_START);
        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new RtlBoxLayout(titles, BoxLayout.Y_AXIS));
        titles.add(label("<html><div" + I18n.htmlAlign() + " style='width:290px'>" + I18n.t("Comment s'est passé votre rendez-vous ?") + "</div></html>",
                Theme.font(Font.BOLD, 20), Color.WHITE));
        titles.add(Box.createVerticalStrut(6));
        titles.add(label(I18n.data(a.serviceName()) + "  ·  " + a.date().format(I18n.date("d MMMM yyyy")) + "  ·  " + a.reference(),
                Theme.font(Font.PLAIN, 13), new Color(255, 255, 255, 215)));
        head.add(titles, BorderLayout.CENTER);
        root.add(head, BorderLayout.NORTH);

        // ---------- body: the form, then the thank-you ----------
        CardLayout cards = new CardLayout();
        JPanel body = new JPanel(cards);
        body.setOpaque(false);
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(BorderFactory.createEmptyBorder(22, 28, 22, 28));

        JLabel meaning = new JLabel(I18n.t("Touchez une étoile pour noter"), JLabel.CENTER);
        meaning.setFont(Theme.font(Font.BOLD, 13));
        meaning.setForeground(Theme.MUTED);
        RoundedPanel meaningChip = new RoundedPanel(30, Theme.NEUTRAL_BG, null);
        meaningChip.setLayout(new BorderLayout());
        meaningChip.setBorder(BorderFactory.createEmptyBorder(6, 16, 6, 16));
        meaningChip.add(meaning);

        JButton send = Buttons.primary(I18n.t("Envoyer mon avis"));
        send.setEnabled(false);
        JPanel tagsBox = new JPanel();
        tagsBox.setOpaque(false);
        tagsBox.setLayout(new RtlBoxLayout(tagsBox, BoxLayout.Y_AXIS));
        tagsBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        WrapPanel tagRow = new WrapPanel(8, 8);
        tagRow.setOpaque(false);
        tagRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        java.util.List<Tag> tags = new java.util.ArrayList<>();
        int[] group = {0};                                         // which set of tags is shown (by score band)

        Stars stars = new Stars(44, 14, n -> {
            meaning.setText(n + "/5  ·  " + meaning(n));
            meaning.setForeground(tone(n));
            meaningChip.setFill(toneBg(n));
            send.setEnabled(n > 0);
            int band = n >= 4 ? 3 : n == 3 ? 2 : 1;
            if (band != group[0]) {                                // new score band: new tags
                group[0] = band;
                tagRow.removeAll();
                tags.clear();
                for (String t : tagsFor(n)) {
                    Tag chip = new Tag(t);
                    tags.add(chip);
                    tagRow.add(chip);
                }
                tagsBox.setVisible(true);
                tagRow.setSize(width - 56, 10);                   // known width: the tags wrap onto the right number of lines
            }
            d.pack();
            d.setSize(width, d.getHeight());
        });
        p.add(centered(stars));
        p.add(Box.createVerticalStrut(12));
        p.add(centered(meaningChip));
        p.add(Box.createVerticalStrut(20));

        tagsBox.add(label(I18n.t("Qu'est-ce qui vous a marqué ?"), Theme.font(Font.BOLD, 13), Theme.DARK));
        tagsBox.add(Box.createVerticalStrut(8));
        tagsBox.add(tagRow);
        tagsBox.add(Box.createVerticalStrut(18));
        tagsBox.setVisible(false);
        p.add(tagsBox);

        JPanel commentHead = new JPanel(new BorderLayout());
        commentHead.setOpaque(false);
        commentHead.setAlignmentX(Component.LEFT_ALIGNMENT);
        commentHead.add(label(I18n.t("Un commentaire ? (facultatif)"), Theme.font(Font.BOLD, 13), Theme.DARK), BorderLayout.LINE_START);
        JLabel counter = label("0 / 400", Theme.font(Font.PLAIN, 12), Theme.MUTED);
        counter.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 4));
        commentHead.add(counter, BorderLayout.LINE_END);
        commentHead.setMaximumSize(new Dimension(Integer.MAX_VALUE, commentHead.getPreferredSize().height));
        p.add(commentHead);
        p.add(Box.createVerticalStrut(8));
        JTextArea comment = new JTextArea(2, 36);
        comment.setLineWrap(true);
        comment.setWrapStyleWord(true);
        comment.setOpaque(false);
        comment.setFont(Theme.font(Font.PLAIN, 14));
        comment.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        comment.putClientProperty("JTextField.placeholderText", I18n.t("Ce qui s'est bien passé, ou ce qui pourrait être amélioré…"));
        comment.getAccessibleContext().setAccessibleName(I18n.t("Un commentaire ? (facultatif)"));
        comment.setDocument(new javax.swing.text.PlainDocument() {   // 400: room left for the tags (500 in all)
            @Override public void insertString(int offs, String str, javax.swing.text.AttributeSet at)
                    throws javax.swing.text.BadLocationException {
                if (str != null && getLength() + str.length() > 400) str = str.substring(0, Math.max(0, 400 - getLength()));
                super.insertString(offs, str, at);
                counter.setText(getLength() + " / 400");
            }
            @Override public void remove(int offs, int len) throws javax.swing.text.BadLocationException {
                super.remove(offs, len);
                counter.setText(getLength() + " / 400");
            }
        });
        comment.setFocusTraversalKeys(KeyboardFocusManager.FORWARD_TRAVERSAL_KEYS, null);   // Tab moves on
        comment.setFocusTraversalKeys(KeyboardFocusManager.BACKWARD_TRAVERSAL_KEYS, null);
        RoundedPanel field = new RoundedPanel(12, Theme.CREAM, Theme.BORDER);
        field.setLayout(new BorderLayout());
        field.setBorder(BorderFactory.createEmptyBorder(1, 1, 1, 1));
        JScrollPane sc = new JScrollPane(comment, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED, JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        sc.setOpaque(false);
        sc.getViewport().setOpaque(false);
        sc.setBorder(null);
        field.add(sc);
        comment.addFocusListener(new java.awt.event.FocusAdapter() {
            @Override public void focusGained(java.awt.event.FocusEvent e) { field.setBorderColor(Theme.ACCENT); }
            @Override public void focusLost(java.awt.event.FocusEvent e) { field.setBorderColor(Theme.BORDER); }
        });
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setPreferredSize(new Dimension(width - 56, 92));
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 92));
        p.add(field);
        p.add(Box.createVerticalStrut(8));
        JLabel note = label("<html><div" + I18n.htmlAlign() + " style='width:360px'>" + I18n.t("Votre avis est transmis au service avec votre nom. Il aide à améliorer l'accueil.") + "</div></html>",
                Theme.font(Font.PLAIN, 12), Theme.MUTED);
        NavIcon lock = new NavIcon("lock", 14);
        lock.setColor(Theme.MUTED);
        note.setIcon(lock);
        note.setIconTextGap(6);
        p.add(note);
        p.add(Box.createVerticalStrut(6));
        JLabel error = label(" ", Theme.font(Font.PLAIN, 13), Theme.ERROR);
        p.add(error);
        p.add(Box.createVerticalStrut(8));

        JButton later = Buttons.secondary(I18n.t("Plus tard"));
        later.addActionListener(e -> {
            d.dispose();
            if (onLater != null) onLater.run();
        });
        JPanel buttons = new JPanel(new GridLayout(1, 2, 12, 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        buttons.add(later);
        buttons.add(send);
        buttons.setPreferredSize(new Dimension(width - 56, 46));
        buttons.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        p.add(buttons);
        body.add(p, "form");

        // the thank-you, shown in place of the form
        JPanel thanks = new JPanel();
        thanks.setOpaque(false);
        thanks.setLayout(new RtlBoxLayout(thanks, BoxLayout.Y_AXIS));
        thanks.setBorder(BorderFactory.createEmptyBorder(34, 28, 34, 28));
        JPanel thanksPage = new JPanel(new GridBagLayout());          // centred in the room the form had
        thanksPage.setOpaque(false);
        thanksPage.add(thanks);
        Pop check = new Pop();
        thanks.add(centered(check));
        thanks.add(Box.createVerticalStrut(16));
        String first = student.fullName().trim().split("\\s+")[0];
        thanks.add(centered(label(I18n.f("Merci, {0} !", first), Theme.font(Font.BOLD, 22), Theme.DARK)));
        thanks.add(Box.createVerticalStrut(6));
        thanks.add(centered(label(I18n.t("Votre avis a été transmis au service."), Theme.font(Font.PLAIN, 14), Theme.MUTED)));
        body.add(thanksPage, "thanks");
        root.add(body, BorderLayout.CENTER);

        send.addActionListener(e -> {
            send.setEnabled(false);
            error.setText(" ");
            final int n = stars.value();
            java.util.List<String> chosen = new java.util.ArrayList<>();
            for (Tag t : tags) if (t.isSelected()) chosen.add(I18n.t(t.fr));
            String own = comment.getText().strip();
            final String text = String.join(" · ", chosen) + (!chosen.isEmpty() && !own.isEmpty() ? " — " : "") + own;
            new SwingWorker<Void, Void>() {
                @Override protected Void doInBackground() throws Exception {
                    new dao.RatingDao().rate(a.id(), student.id(), n, text);
                    return null;
                }
                @Override protected void done() {
                    try {
                        get();
                        cards.show(body, "thanks");
                        check.play();
                        if (after != null) after.run();
                        Timer close = new Timer(Motion.reduced() ? 2600 : 1900, ev -> d.dispose());
                        close.setRepeats(false);
                        close.start();
                    } catch (Exception ex) {
                        String rule = dao.BookingRuleException.messageOf(ex);
                        if (rule == null) ex.printStackTrace();
                        error.setText(rule != null ? rule : I18n.t("L'avis n'a pas pu être enregistré. Réessayez."));
                        send.setEnabled(rule == null);
                    }
                }
            }.execute();
        });

        d.setContentPane(root);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.applyComponentOrientation(I18n.orientation());
        root.setPreferredSize(null);
        d.pack();
        d.setSize(new Dimension(width, d.getHeight()));
        d.setResizable(false);
        d.setLocationRelativeTo(owner);
        return d;
    }

    // ---------- shown by itself after login ----------
    private static final java.util.prefs.Preferences ASKED = java.util.prefs.Preferences.userRoot().node("dz/usto/rdv/rating");
    private static final int MAX_AUTO = 3;

    /**
     * Right after a student signs in: if a finished appointment waits for a rating, the window opens by itself,
     * once the welcome animation (and the first-login guide) are over. Offered at most 3 times per appointment;
     * the notice in "Mes rendez-vous" stays until it is rated.
     */
    public static void offerAfterLogin(AppShell shell, User student, Runnable after) {
        new SwingWorker<Appointment, Void>() {
            @Override protected Appointment doInBackground() throws Exception {
                for (int id : new dao.RatingDao().unrated(student.id())) {
                    if (ASKED.getInt(student.id() + "." + id, 0) < MAX_AUTO) return new dao.AppointmentDao().findById(id);
                }
                return null;
            }
            @Override protected void done() {
                Appointment a;
                try {
                    a = get();
                } catch (Exception ex) {
                    return;
                }
                if (a == null || a.status() != AppointmentStatus.DONE) return;
                long[] quietSince = {0};
                Timer wait = new Timer(300, null);
                wait.addActionListener(e -> {
                    if (!shell.isDisplayable()) { wait.stop(); return; }
                    boolean busy = (shell.getGlassPane() instanceof WelcomeOverlay && shell.getGlassPane().isVisible())
                            || shell.isGuiding() || !shell.isActive();
                    if (busy) { quietSince[0] = 0; return; }
                    if (quietSince[0] == 0) { quietSince[0] = System.currentTimeMillis(); return; }
                    if (System.currentTimeMillis() - quietSince[0] < 1200) return;   // let the guide start first, if it must
                    wait.stop();
                    String key = student.id() + "." + a.id();
                    ASKED.putInt(key, ASKED.getInt(key, 0) + 1);
                    show(shell, student, a, after, null);
                });
                wait.start();
            }
        }.execute();
    }

    /** A quick tag: a pill that can be switched on and off. */
    private static final class Tag extends JToggleButton {
        final String fr;

        Tag(String fr) {
            super(I18n.t(fr));
            this.fr = fr;
            setFont(Theme.font(Font.PLAIN, 13));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setBorder(BorderFactory.createEmptyBorder(7, 14, 7, 14));
            getModel().addChangeListener(e -> repaint());
        }

        /** Room for the bold text of the chosen state, so choosing a tag never cuts its name. */
        @Override public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(Theme.font(Font.BOLD, 13));
            Insets in = getInsets();
            return new Dimension(fm.stringWidth(getText()) + in.left + in.right + 4, fm.getHeight() + in.top + in.bottom);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean on = isSelected(), hover = getModel().isRollover();
            g2.setColor(on ? Theme.PEACH : hover ? Theme.HOVER : Theme.SURFACE);
            g2.fillRoundRect(0, 0, w - 1, h - 1, h, h);
            g2.setColor(on ? Theme.PRIMARY : isFocusOwner() ? Theme.ACCENT : Theme.BORDER);
            g2.setStroke(new BasicStroke(on ? 1.6f : 1f));
            g2.drawRoundRect(0, 0, w - 1, h - 1, h, h);
            g2.dispose();
            setForeground(on ? Theme.PRIMARY_TEXT : Theme.DARK);
            setFont(Theme.font(on ? Font.BOLD : Font.PLAIN, 13));
            super.paintComponent(g);
        }
    }

    /** The green check of the thank-you: it grows in with a small bounce. */
    private static final class Pop extends JComponent {
        private double k = 1;
        private final Motion.Spring spring = new Motion.Spring(0, 0.55, 0.45, 0.002, v -> { k = v; repaint(); });

        Pop() {
            setPreferredSize(new Dimension(76, 76));
            setMaximumSize(new Dimension(76, 76));
        }

        void play() {
            if (Motion.reduced()) return;
            k = 0;
            spring.animateTo(1);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            double s = Math.max(0, k);
            g2.translate(38, 38);
            g2.scale(s, s);
            g2.setColor(Theme.SUCCESS_BG);
            g2.fillOval(-38, -38, 76, 76);
            g2.setColor(Theme.SUCCESS);
            g2.fillOval(-27, -27, 54, 54);
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.drawLine(-11, 1, -3, 9);
            g2.drawLine(-3, 9, 12, -7);
            g2.dispose();
        }
    }

    private static JComponent centered(JComponent c) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(c);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
        return row;
    }

    /** Five stars to choose from: click, or arrows / 1–5 on the keyboard. */
    static final class Stars extends JComponent {
        private final int SIZE, GAP;
        private final java.util.function.IntConsumer onChange;
        private int value, hover;
        private double pop = 1;                           // the chosen star grows a little, then settles
        private final Motion.Spring popper = new Motion.Spring(1, 0.5, 0.35, 0.002, v -> { pop = v; repaint(); });

        Stars(java.util.function.IntConsumer onChange) {
            this(34, 8, onChange);
        }

        Stars(int starSize, int gap, java.util.function.IntConsumer onChange) {
            this.SIZE = starSize;
            this.GAP = gap;
            this.onChange = onChange;
            setFocusable(true);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            Dimension size = new Dimension(5 * SIZE + 4 * GAP + 8, SIZE + 14);
            setPreferredSize(size);
            setMaximumSize(size);
            getAccessibleContext().setAccessibleName(I18n.t("Note de 1 à 5 étoiles"));
            MouseAdapter m = new MouseAdapter() {
                @Override public void mouseMoved(MouseEvent e) { hover = at(e.getX()); repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = 0; repaint(); }
                @Override public void mouseClicked(MouseEvent e) { requestFocusInWindow(); set(at(e.getX())); }
            };
            addMouseListener(m);
            addMouseMotionListener(m);
            addKeyListener(new KeyAdapter() {
                @Override public void keyPressed(KeyEvent e) {
                    boolean rtl = !getComponentOrientation().isLeftToRight();
                    int k = e.getKeyCode();
                    if (k >= KeyEvent.VK_1 && k <= KeyEvent.VK_5) set(k - KeyEvent.VK_0);
                    else if (k >= KeyEvent.VK_NUMPAD1 && k <= KeyEvent.VK_NUMPAD5) set(k - KeyEvent.VK_NUMPAD0);
                    else if (k == KeyEvent.VK_UP || k == (rtl ? KeyEvent.VK_LEFT : KeyEvent.VK_RIGHT)) set(Math.min(5, value + 1));
                    else if (k == KeyEvent.VK_DOWN || k == (rtl ? KeyEvent.VK_RIGHT : KeyEvent.VK_LEFT)) set(Math.max(1, value - 1));
                }
            });
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusGained(java.awt.event.FocusEvent e) { repaint(); }
                @Override public void focusLost(java.awt.event.FocusEvent e) { repaint(); }
            });
        }

        /** A plain JComponent has none: screen readers hear this as a slider named "Note de 1 à 5 étoiles". */
        @Override public javax.accessibility.AccessibleContext getAccessibleContext() {
            if (accessibleContext == null) accessibleContext = new AccessibleJComponent() {
                @Override public javax.accessibility.AccessibleRole getAccessibleRole() {
                    return javax.accessibility.AccessibleRole.SLIDER;
                }
            };
            return accessibleContext;
        }

        int value() { return value; }

        void set(int n) {
            if (n < 1 || n > 5) return;
            value = n;
            if (!Motion.reduced()) {
                pop = 1.28;
                popper.animateTo(1);
            }
            getAccessibleContext().setAccessibleDescription(n + "/5 – " + meaning(n));
            onChange.accept(n);
            repaint();
        }

        /** Which star is under x (1–5), 0 if none; right to left in Arabic. */
        private int at(int x) {
            int i = (x - 4) / (SIZE + GAP) + 1;
            if (i < 1 || i > 5) return 0;
            return getComponentOrientation().isLeftToRight() ? i : 6 - i;
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int shown = hover > 0 ? hover : value;
            boolean ltr = getComponentOrientation().isLeftToRight();
            for (int i = 1; i <= 5; i++) {
                int slot = ltr ? i - 1 : 5 - i;
                int x = 4 + slot * (SIZE + GAP);
                if (i == value && pop != 1) {                          // the star just chosen, scaled about its centre
                    int grown = (int) Math.round(SIZE * pop);
                    paintStar(g2, x - (grown - SIZE) / 2, 4 - (grown - SIZE) / 2, grown, true);
                } else {
                    paintStar(g2, x, 4, SIZE, i <= shown);
                }
            }
            if (isFocusOwner()) {
                g2.setColor(Theme.ACCENT);
                g2.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1f, new float[]{3f, 3f}, 0f));
                g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 10, 10);
            }
            g2.dispose();
        }
    }

    /** One five-pointed star in a size × size box, filled (gold) or empty (outline). */
    static void paintStar(Graphics2D g2, int x, int y, int size, boolean filled) {
        Path2D star = new Path2D.Double();
        double cx = x + size / 2.0, cy = y + size / 2.0 + size * 0.04, outer = size / 2.0, inner = outer * 0.45;
        for (int k = 0; k < 10; k++) {
            double r = k % 2 == 0 ? outer : inner, ang = -Math.PI / 2 + k * Math.PI / 5;
            double px = cx + r * Math.cos(ang), py = cy + r * Math.sin(ang);
            if (k == 0) star.moveTo(px, py); else star.lineTo(px, py);
        }
        star.closePath();
        if (filled) {
            g2.setColor(new Color(0xE0A526));
            g2.fill(star);
        }
        g2.setColor(filled ? new Color(0xB9831A) : Theme.FIELD_BORDER);
        g2.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.draw(star);
    }

    /** One filled star (the "★" character is missing from some fonts, Arabic ones in particular). */
    public static Icon starIcon(int size) {
        return new Icon() {
            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                paintStar(g2, x, y, size, true);
                g2.dispose();
            }
        };
    }

    /** A row of n filled stars out of 5, for lists and summaries (always left to right: it reads as a number). */
    public static Icon starsIcon(int n, int size) {
        return new Icon() {
            @Override public int getIconWidth() { return 5 * size + 4 * 2; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                for (int i = 0; i < 5; i++) paintStar(g2, x + i * (size + 2), y, size, i < n);
                g2.dispose();
            }
        };
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}
