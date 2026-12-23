package ui.student;

import ui.common.Feedback;
import ui.common.A11y;
import ui.common.CalendarFile;
import ui.common.Receipt;
import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.AppointmentDao;
import model.User;
import ui.common.Buttons;
import ui.common.PageHeader;
import ui.common.RoundedPanel;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagLayout;
import java.awt.RenderingHints;

public class BookingScreen extends JPanel {
    private final User user;
    private BookingState state;
    private StepIndicator indicator;
    private CardLayout cards;
    private JPanel content;
    private JButton back;
    private JButton next;
    private DateStep dateStep;
    private InfoStep infoStep;
    private ConfirmStep confirmStep;
    private JPanel donePane;                           // the ticket shown once booked
    /** A message inside the page (slot just taken, a service rule, a failed save) instead of a pop-up window. */
    private Notice notice;
    private Draft draft;
    /** "Recommencer": shown once the student has started choosing. */
    private JLabel restart;
    private int step;

    // =====================================================================
    // The booking in progress, kept while the student is signed in
    // =====================================================================
    /** What was chosen so far and on which step, so leaving the page (or changing language) loses nothing. */
    private static final class Draft {
        final BookingState state;
        int step;
        Draft(BookingState state) { this.state = state; }
    }
    private static final java.util.Map<Integer, Draft> DRAFTS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Forgets the student's booking in progress (logout, or the session ended). */
    public static void forget(int userId) { DRAFTS.remove(userId); }

    /**
     * A booking that starts on {@code day} (a day clicked in the calendar of "Mes rendez-vous").
     * A booking already in progress keeps its service and goes straight to the date step.
     */
    public static void startOn(int userId, java.time.LocalDate day) {
        Draft d = DRAFTS.get(userId);
        if (d == null || d.step >= 4) d = new Draft(new BookingState());
        d.state.date = day;
        d.state.time = null;
        d.state.wantedDate = day;
        d.step = d.state.service != null ? 1 : 0;
        DRAFTS.put(userId, d);
    }

    public BookingScreen(User user) {
        this.user = user;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));
        Draft kept = DRAFTS.get(user.id());
        build(kept);
    }

    /** A new, empty booking (first visit, "Recommencer", "Prendre un autre rendez-vous"). */
    private void build() {
        DRAFTS.remove(user.id());
        build(null);
    }

    /** Builds the whole page: empty, or back where the student left a booking ({@code kept}). */
    private void build(Draft kept) {
        removeAll();
        draft = kept != null ? kept : new Draft(new BookingState());
        DRAFTS.put(user.id(), draft);
        state = draft.state;
        state.studentId = user.id();
        indicator = new StepIndicator();
        cards = new CardLayout();
        content = new JPanel(cards);
        back = Buttons.secondary(I18n.t("Retour"));
        next = Buttons.primary(I18n.t("Continuer"));
        step = 0;
        dateStep = new DateStep(state, this::refreshButtons);
        infoStep = new InfoStep(state, user, this::refreshButtons);
        confirmStep = new ConfirmStep(state, user);

        add(new PageHeader(I18n.t("Espace étudiant / Prendre rendez-vous"), I18n.t("Prendre rendez-vous"),
                I18n.t("Réservez un rendez-vous avec le service de votre choix en 4 étapes.")));
        add(Box.createVerticalStrut(20));
        indicator.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(indicator);
        add(Box.createVerticalStrut(16));
        notice = new Notice();
        add(notice);
        add(notice.gap);                                   // the space under it, shown with it

        content.setOpaque(false);
        content.add(new ServiceStep(state, user.id(), this::refreshButtons), "s0");
        content.add(dateStep, "s1");
        content.add(infoStep, "s2");
        content.add(confirmStep, "s3");
        donePane = new JPanel(new BorderLayout());
        donePane.setOpaque(false);
        content.add(donePane, "done");

        // at least 500 px high, but taller when a step needs more room (e.g. many services)
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER) {
            @Override public Dimension getPreferredSize() {
                Dimension d = super.getPreferredSize();
                return new Dimension(d.width, Math.max(500, d.height));
            }
        };
        card.setLayout(new BorderLayout());
        card.setBorder(BorderFactory.createEmptyBorder(28, 28, 28, 28));
        card.add(content, BorderLayout.CENTER);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setMinimumSize(new Dimension(0, 200));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        add(card);

        add(Box.createVerticalStrut(16));
        add(navigation());
        int resumeAt = kept == null ? 0 : Math.min(kept.step, 3);
        go(resumeAt);
        if (resumeAt >= 1 && state.time != null) checkKeptSlot(resumeAt);
        if (state.wantedDate != null) {
            String day = state.wantedDate.format(I18n.date("EEEE d MMMM"));
            notice.info(I18n.f("Rendez-vous le {0}", day),
                    state.service == null ? I18n.t("Choisissez d'abord le service. Ce jour sera retenu s'il a des créneaux libres.")
                                          : I18n.t("Choisissez maintenant l'horaire qui vous convient."));
        }
        revalidate();
        repaint();
    }

    /**
     * Back on a kept booking: the chosen time may have been taken meanwhile. Then the student goes back to
     * the times with a message, instead of discovering it only at "Confirmer".
     */
    private void checkKeptSlot(int resumeAt) {
        final BookingState s = state;
        final java.time.LocalDate date = s.date;
        final java.time.LocalTime time = s.time;
        new SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() throws Exception {
                return new dao.AvailabilityDao().findFreeTimes(s.service.id(), date, s.service.durationMin()).contains(time);
            }
            @Override protected void done() {
                try {
                    if (get() || s != state) return;                             // still free
                    if (s.time != null && !time.equals(s.time)) return;          // the student already chose another
                    s.time = null;
                    go(1);
                    notice.show(I18n.t("Créneau indisponible"),
                            I18n.t("Le créneau que vous aviez choisi n'est plus libre. Choisissez un autre horaire."), false);
                } catch (Exception ex) {
                    ex.printStackTrace();                        // unknown: "Confirmer" checks it again anyway
                }
            }
        }.execute();
    }

    private JPanel navigation() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setAlignmentX(Component.LEFT_ALIGNMENT);
        bar.setPreferredSize(new Dimension(100, 46));
        bar.setMinimumSize(new Dimension(0, 46));
        bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));

        back.addActionListener(e -> { notice.close(); go(step - 1); });
        next.addActionListener(e -> { notice.close(); onNext(); });

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        left.setOpaque(false);
        left.add(back);
        restart = new JLabel(I18n.t("Recommencer"));
        restart.setFont(Theme.font(Font.BOLD, 13));
        restart.setForeground(Theme.ACCENT);
        restart.setBorder(BorderFactory.createEmptyBorder(12, 18, 12, 18));
        restart.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        restart.setToolTipText(I18n.t("Effacer vos choix et reprendre à la première étape"));
        restart.getAccessibleContext().setAccessibleName(I18n.t("Recommencer"));
        restart.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) { build(); }
        });
        A11y.keyboardClick(restart, this::build);
        left.add(restart);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        right.setOpaque(false);
        right.add(next);
        bar.add(left, BorderLayout.LINE_START);
        bar.add(right, BorderLayout.LINE_END);
        return bar;
    }

    private void onNext() {
        if (step < 3) go(step + 1);
        else save();
    }

    private void go(int s) {
        step = s;
        draft.step = s;
        if (restart != null) restart.setVisible(s > 0);
        cards.show(content, "s" + s);
        indicator.setCurrent(s);
        back.setVisible(s > 0);
        next.setVisible(true);
        next.setText(s == 3 ? I18n.t("Confirmer le rendez-vous") : I18n.t("Continuer"));
        int w = next.getFontMetrics(next.getFont()).stringWidth(next.getText()) + 64;
        next.setPreferredSize(new Dimension(w, 46));
        if (s == 1) dateStep.refresh();     // dates and times of the chosen service
        if (s == 2) infoStep.refresh();     // reasons of the chosen service, student details
        if (s == 3) confirmStep.refresh();  // summary
        refreshButtons();
        revalidate();
    }

    private void refreshButtons() {
        boolean ok = switch (step) {
            case 0 -> state.service != null;
            case 1 -> state.date != null && state.time != null;
            case 2 -> state.reason != null && !state.reason.isBlank();
            default -> true;
        };
        next.setEnabled(ok);
    }

    /** Saves the appointment in MySQL, after checking the slot is still free. */
    private void save() {
        Feedback.busy(next, true, I18n.t("Enregistrement…"));   // stays blue, with a spinner
        back.setEnabled(false);
        final BookingState s = state;

        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws Exception {
                AppointmentDao dao = new AppointmentDao();
                if (dao.isSlotTaken(s.service.id(), s.date, s.time)) return null;
                return dao.create(user.id(), s.service.id(), s.date, s.time,
                        s.service.durationMin(), s.reason, s.notes);
            }
            @Override protected void done() {
                Feedback.busy(next, false, null);
                back.setEnabled(true);
                try {
                    String reference = get();
                    if (reference == null) {
                        s.time = null;
                        go(1);                                       // back to the times, the message above them
                        notice.show(I18n.t("Créneau indisponible"),
                                I18n.t("Ce créneau vient d'être réservé par un autre étudiant.\n").strip()
                              + " " + I18n.t("Veuillez choisir un autre horaire."), false);
                    } else {
                        showDone(reference, confirmStep.autoConfirm());
                    }
                } catch (Exception ex) {
                    String rule = dao.BookingRuleException.messageOf(ex);   // a rule of the service said no
                    if (rule != null) {
                        s.time = null;
                        go(1);
                        notice.show(I18n.t("Réservation impossible"), rule, false);
                        return;
                    }
                    ex.printStackTrace();
                    go(3);                                           // the summary stays: "Confirmer" tries again
                    notice.show(I18n.t("Erreur"), I18n.t("L'enregistrement a échoué. Veuillez réessayer."), true);
                }
            }
        }.execute();
    }

    /** The appointment just booked, as a ticket (see {@link BookedTicket}). */
    private void showDone(String reference, boolean confirmed) {
        int id;
        try {
            id = Integer.parseInt(reference.replaceAll("\\D", ""));   // RDV-0031 -> 31
        } catch (NumberFormatException ex) {
            id = 0;
        }
        DRAFTS.remove(user.id());                          // sent: the next visit starts a new booking
        restart.setVisible(false);
        donePane.removeAll();
        donePane.add(BookedTicket.of(state, reference, confirmed, id, user, this::build));
        indicator.setCurrent(4); // all steps done
        cards.show(content, "done");
        back.setVisible(false);
        next.setVisible(false);
        revalidate();
        repaint();
    }

    private static JLabel centered(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.CENTER_ALIGNMENT);
        return l;
    }

    // =====================================================================
    // Notice: the message inside the page
    // =====================================================================
    /**
     * A coloured box above the steps: amber for "choose something else" (slot taken, a rule), red for a
     * failure. It does not block the page like a pop-up: the student reads it and goes on. "×" closes it,
     * and it also goes away at the next "Continuer" or "Retour". Screen readers hear it when it appears.
     */
    private static final class Notice extends RoundedPanel {
        private final JLabel title = new JLabel();
        private final JLabel text = new JLabel();
        private final Mark mark = new Mark();
        final Component gap = Box.createVerticalStrut(14);
        private boolean error;

        Notice() {
            super(14, Theme.WARNING_BG, Theme.WARNING);
            setLayout(new BorderLayout(12, 0));
            setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 10));
            setAlignmentX(Component.LEFT_ALIGNMENT);
            JPanel words = new JPanel();
            words.setOpaque(false);
            words.setLayout(new RtlBoxLayout(words, BoxLayout.Y_AXIS));
            title.setFont(Theme.font(Font.BOLD, 14));
            text.setFont(Theme.font(Font.PLAIN, 13));
            title.setAlignmentX(Component.LEFT_ALIGNMENT);
            text.setAlignmentX(Component.LEFT_ALIGNMENT);
            words.add(title);
            words.add(Box.createVerticalStrut(3));
            words.add(text);
            JPanel markBox = new JPanel(new BorderLayout());
            markBox.setOpaque(false);
            markBox.add(mark, BorderLayout.NORTH);
            JButton x = new JButton("\u00D7");                   // ×
            x.setFont(Theme.font(Font.PLAIN, 20));
            x.setContentAreaFilled(false);
            x.setBorderPainted(false);
            x.setFocusPainted(false);
            x.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            x.setToolTipText(I18n.t("Fermer"));
            x.getAccessibleContext().setAccessibleName(I18n.t("Fermer"));
            x.addActionListener(e -> close());
            JPanel xBox = new JPanel(new BorderLayout());
            xBox.setOpaque(false);
            xBox.add(x, BorderLayout.NORTH);
            add(markBox, BorderLayout.LINE_START);
            add(words, BorderLayout.CENTER);
            add(xBox, BorderLayout.LINE_END);
            setVisible(false);
            gap.setVisible(false);
        }

        void show(String head, String message, boolean isError) {
            paint(head, message, isError ? Theme.ERROR : Theme.WARNING, isError ? Theme.ERROR_BG : Theme.WARNING_BG, false);
            error = isError;
        }

        /** The blue kind: information, nothing went wrong. */
        void info(String head, String message) {
            paint(head, message, Theme.PRIMARY_TEXT, Theme.PEACH, true);
            error = false;
        }

        private void paint(String head, String message, Color fg, Color bg, boolean info) {
            setFill(bg);
            setBorderColor(fg);
            mark.color = fg;
            mark.info = info;
            title.setText(head);
            title.setForeground(fg);
            text.setText("<html><div" + I18n.htmlAlign() + " style='width:520px'>" + message.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") + "</div></html>");
            text.setForeground(Theme.DARK);
            getAccessibleContext().setAccessibleName(head + ". " + message);
            setVisible(true);
            gap.setVisible(true);
            setMaximumSize(new Dimension(Integer.MAX_VALUE, getPreferredSize().height));
            revalidate();
            repaint();
            Feedback.fadeIn(title, fg);                           // appears softly, without blocking anything
            Feedback.fadeIn(text, Theme.DARK);
            javax.swing.SwingUtilities.invokeLater(() -> scrollRectToVisible(new java.awt.Rectangle(getSize())));
            if (getAccessibleContext() != null) {
                getAccessibleContext().firePropertyChange(javax.accessibility.AccessibleContext.ACCESSIBLE_NAME_PROPERTY, null, head);
            }
        }

        void close() {
            if (!isVisible()) return;
            setVisible(false);
            gap.setVisible(false);
            revalidate();
        }

        boolean isError() { return error; }

        /** The round "!" at the start of the box. */
        private static final class Mark extends JComponent {
            Color color = Theme.WARNING;
            boolean info;                                       // "i" instead of "!"

            Mark() { setPreferredSize(new Dimension(22, 22)); }

            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(color);
                g2.fillOval(1, 1, 20, 20);
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                if (info) {
                    g2.fillOval(9, 4, 4, 4);
                    g2.drawLine(11, 10, 11, 16);
                } else {
                    g2.drawLine(11, 6, 11, 12);
                    g2.fillOval(9, 14, 4, 4);
                }
                g2.dispose();
            }
        }
    }
}
