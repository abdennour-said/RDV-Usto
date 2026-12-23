package ui.manager;

import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.AppointmentDao;
import dao.BookingRuleException;
import dao.AvailabilityDao;
import model.Appointment;
import model.AppointmentStatus;
import ui.common.Buttons;
import ui.common.InfoRow;
import ui.common.PageHeader;
import ui.common.RoundedPanel;
import ui.common.DatePickerField;
import ui.common.StatusChip;
import ui.common.PersonCell;
import ui.common.Theme;
import ui.common.ApptParts;
import ui.common.A11y;
import ui.common.ServiceIcon;
import ui.common.Feedback;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import javax.swing.SwingUtilities;
import javax.swing.JComponent;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Rectangle;
import java.awt.GridLayout;
import java.awt.Font;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Manager page "Détail du rendez-vous": all the information, then Confirmer / Refuser / Reporter.
 * "Reporter" opens an inline card under the details (no dialog): new date, one of the free start times, confirm.
 */
public class AppointmentDetailScreen extends JPanel {
    private static final Color RED = Theme.ERROR;
    private static DateTimeFormatter DATE_LONG() { return I18n.date("d MMMM yyyy"); }
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private final AppointmentDao dao = new AppointmentDao();
    private final AvailabilityDao availDao = new AvailabilityDao();
    private final Runnable onBack;
    private Appointment appt;

    /** Rebuilt on each change: the coloured summary, then the request and the actions side by side. */
    private final JPanel card = new JPanel();
    private final JLabel message = new JLabel(" ");

    // inline "Reporter le rendez-vous" card
    private final RoundedPanel postponeCard = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
    private final Component postponeGap = Box.createVerticalStrut(16);
    private final JLabel postponeCurrent = new JLabel(" ");
    private final DatePickerField postponeDate = new DatePickerField(LocalDate.now(), false);
    private final JComboBox<String> postponeTimes = new JComboBox<>();
    private final JLabel postponeInfo = new JLabel(" ");
    private final JLabel postponeError = new JLabel(" ");
    private final JButton postponeSave = Buttons.primary(I18n.t("Confirmer le report"));
    private JButton postponeButton;          // "Reporter" in the main card, disabled while the card is open
    private int timesRequest;                // ignores answers of an older free-times request

    public AppointmentDetailScreen(Appointment appointment, Runnable onBack) {
        this.appt = appointment;
        this.onBack = onBack;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        add(backLink());
        add(Box.createVerticalStrut(10));
        add(new PageHeader(Crumbs.t("Mon service / Rendez-vous / Détail"), I18n.t("Détail du rendez-vous"),
                I18n.t("Consultez la demande et prenez une décision.")));
        add(Box.createVerticalStrut(22));

        card.setOpaque(false);
        card.setLayout(new RtlBoxLayout(card, BoxLayout.Y_AXIS));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(card);
        add(postponeGap);
        add(buildPostponeCard());
        postponeGap.setVisible(false);
        add(Box.createVerticalStrut(8));

        message.setFont(Theme.font(Font.PLAIN, 13));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(message);

        render();
    }

    // =====================================================================
    // Page content
    // =====================================================================
    private void render() {
        card.removeAll();
        Appointment a = appt;
        card.add(hero(a));
        card.add(Box.createVerticalStrut(18));

        JPanel cols = new JPanel(new java.awt.GridBagLayout());
        cols.setOpaque(false);
        cols.setAlignmentX(Component.LEFT_ALIGNMENT);
        java.awt.GridBagConstraints g = new java.awt.GridBagConstraints();
        g.gridy = 0;
        g.fill = java.awt.GridBagConstraints.BOTH;
        g.weighty = 1;
        g.gridx = 0;
        g.weightx = 1;
        cols.add(requestCard(a), g);
        g.gridx = 1;
        g.weightx = 0;
        g.insets = new java.awt.Insets(0, 18, 0, 0);
        if (!getComponentOrientation().isLeftToRight()) g.insets = new java.awt.Insets(0, 0, 0, 18);
        cols.add(actionsCard(a), g);
        cols.setMaximumSize(new Dimension(Integer.MAX_VALUE, cols.getPreferredSize().height));
        card.add(cols);
        card.applyComponentOrientation(getComponentOrientation());

        card.revalidate();
        card.repaint();
    }

    /** "‹ Retour aux rendez-vous" at the top, where a back link is expected. */
    private JComponent backLink() {
        boolean ltr = I18n.orientation().isLeftToRight();
        JLabel l = new JLabel((ltr ? "\u2039  " : "\u203A  ") + I18n.t("Retour aux rendez-vous"));
        l.setFont(Theme.font(Font.BOLD, 13));
        l.setForeground(Theme.ACCENT);
        l.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        l.getAccessibleContext().setAccessibleName(I18n.t("Retour aux rendez-vous"));
        l.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) { onBack.run(); }
        });
        A11y.keyboardClick(l, onBack);
        return l;
    }

    /** The coloured summary: service, reference, status; the day as a calendar page, the time, how far away. */
    private JComponent hero(Appointment a) {
        JPanel h = new JPanel(new BorderLayout(0, 18)) {
            @Override protected void paintComponent(java.awt.Graphics gr) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) gr.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth(), hh = getHeight();
                java.awt.Shape shape = new java.awt.geom.RoundRectangle2D.Float(0, 0, w, hh, 22, 22);
                g2.setPaint(new java.awt.GradientPaint(0, 0, Theme.PRIMARY, w, hh, Theme.GRADIENT_END));
                g2.fill(shape);
                g2.clip(shape);
                g2.setColor(new Color(255, 255, 255, 22));
                g2.fill(new java.awt.geom.Ellipse2D.Float(w - 260, -140, 380, 380));
                g2.setColor(new Color(255, 255, 255, 14));
                g2.fill(new java.awt.geom.Ellipse2D.Float(-80, hh - 80, 200, 200));
                g2.dispose();
            }
        };
        h.setOpaque(false);
        h.setAlignmentX(Component.LEFT_ALIGNMENT);
        h.setBorder(BorderFactory.createEmptyBorder(24, 30, 24, 30));

        JPanel top = new JPanel(new BorderLayout(14, 0));
        top.setOpaque(false);
        JLabel badge = new JLabel(ServiceIcon.forService(a.serviceId(), a.serviceName(), 24, Theme.PRIMARY_TEXT)) {
            @Override protected void paintComponent(java.awt.Graphics gr) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) gr.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Color.WHITE);
                g2.fillOval(0, 0, getWidth() - 1, getHeight() - 1);
                g2.dispose();
                super.paintComponent(gr);
            }
        };
        badge.setHorizontalAlignment(JLabel.CENTER);
        badge.setPreferredSize(new Dimension(50, 50));
        JPanel badgeBox = new JPanel(new BorderLayout());
        badgeBox.setOpaque(false);
        badgeBox.add(badge, BorderLayout.NORTH);
        top.add(badgeBox, BorderLayout.LINE_START);
        JPanel names = ApptParts.column();
        names.add(ApptParts.label(I18n.t("Rendez-vous #") + a.reference(), Theme.font(Font.BOLD, 26), Color.WHITE));
        names.add(Box.createVerticalStrut(2));
        names.add(ApptParts.label(I18n.data(a.serviceName()), Theme.font(Font.PLAIN, 14), new Color(255, 255, 255, 210)));
        top.add(names, BorderLayout.CENTER);
        JPanel pillBox = new JPanel(new BorderLayout());
        pillBox.setOpaque(false);
        String status = a.status() == AppointmentStatus.PENDING ? I18n.t("En attente de validation") : a.status().label();
        pillBox.add(new ApptParts.Pill(status, ApptParts.fg(a.status())), BorderLayout.NORTH);
        top.add(pillBox, BorderLayout.LINE_END);
        h.add(top, BorderLayout.NORTH);

        JPanel when = new JPanel(new BorderLayout(16, 0));
        when.setOpaque(false);
        when.add(new ApptParts.DayPage(a.date()), BorderLayout.LINE_START);
        JPanel words = ApptParts.column();
        String day = a.date().format(I18n.date("EEEE d MMMM yyyy"));
        day = Character.toUpperCase(day.charAt(0)) + day.substring(1);
        words.add(Box.createVerticalStrut(4));
        words.add(ApptParts.label(day, Theme.font(Font.BOLD, 18), Color.WHITE));
        words.add(Box.createVerticalStrut(4));
        words.add(ApptParts.label(a.startTime().format(TIME) + " – " + a.startTime().plusMinutes(a.durationMin()).format(TIME)
                + "  ·  " + a.durationMin() + I18n.t(" min"), Theme.font(Font.PLAIN, 14), new Color(255, 255, 255, 215)));
        String rel = ApptParts.relative(a.date());
        if (a.status() != AppointmentStatus.CANCELLED) {
            words.add(Box.createVerticalStrut(6));
            JPanel relRow = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            relRow.setOpaque(false);
            relRow.setAlignmentX(Component.LEFT_ALIGNMENT);
            relRow.add(new ApptParts.Pill(rel, null));
            words.add(relRow);
        }
        when.add(words, BorderLayout.CENTER);
        h.add(when, BorderLayout.CENTER);
        h.setMaximumSize(new Dimension(Integer.MAX_VALUE, h.getPreferredSize().height));
        return h;
    }

    /** The request: where it stands, who asked, why. */
    private JComponent requestCard(Appointment a) {
        RoundedPanel c = new RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        c.setLayout(new RtlBoxLayout(c, BoxLayout.Y_AXIS));
        c.setBorder(BorderFactory.createEmptyBorder(22, 26, 18, 26));
        c.add(ApptParts.label(I18n.t("Détails de la demande"), Theme.font(Font.BOLD, 17), Theme.DARK));
        c.add(Box.createVerticalStrut(16));
        ApptParts.Progress progress = new ApptParts.Progress(a.status());
        progress.setAlignmentX(Component.LEFT_ALIGNMENT);
        c.add(progress);
        c.add(Box.createVerticalStrut(16));
        c.add(row(new ApptParts.Glyph(ApptParts.Glyph.PERSON), I18n.t("Étudiant"), PersonCell.inline(a.studentId(), a.studentName())));
        c.add(line());
        c.add(row(new ApptParts.Glyph(ApptParts.Glyph.TAG), I18n.t("Motif"),
                ApptParts.para(a.reason() == null || a.reason().isBlank() ? "—" : I18n.data(a.reason()), Theme.font(Font.BOLD, 14), Theme.DARK, 420)));
        c.add(line());
        c.add(row(new ApptParts.Glyph(ApptParts.Glyph.CLOCK), I18n.t("Durée"),
                ApptParts.label(a.durationMin() + I18n.t(" min"), Theme.font(Font.BOLD, 14), Theme.DARK)));
        c.add(Box.createVerticalGlue());
        return c;
    }

    private static JComponent row(ApptParts.Glyph icon, String name, JComponent value) {
        JPanel r = new JPanel(new BorderLayout(14, 0));
        r.setOpaque(false);
        r.setAlignmentX(Component.LEFT_ALIGNMENT);
        r.setBorder(BorderFactory.createEmptyBorder(10, 0, 10, 0));
        r.add(ApptParts.circled(icon), BorderLayout.LINE_START);
        JPanel words = ApptParts.column();
        words.add(ApptParts.label(name, Theme.font(Font.PLAIN, 12), Theme.MUTED));
        words.add(Box.createVerticalStrut(3));
        value.setAlignmentX(Component.LEFT_ALIGNMENT);
        words.add(value);
        r.add(words, BorderLayout.CENTER);
        r.setMaximumSize(new Dimension(Integer.MAX_VALUE, r.getPreferredSize().height));
        return r;
    }

    private static JComponent line() {
        JPanel l = new JPanel();
        l.setBackground(Theme.BORDER);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        l.setPreferredSize(new Dimension(10, 1));
        l.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        return l;
    }

    /** What the manager can do now, one full-width button per action; the "no" apart, at the bottom, in red. */
    private JComponent actionsCard(Appointment a) {
        AppointmentStatus s = a.status();
        boolean pending = s == AppointmentStatus.PENDING;
        boolean open = pending || s == AppointmentStatus.CONFIRMED;
        boolean canFinish = s == AppointmentStatus.CONFIRMED || s == AppointmentStatus.IN_PROGRESS;

        RoundedPanel c = new RoundedPanel(18, Theme.SURFACE, Theme.BORDER) {
            @Override public Dimension getPreferredSize() { return new Dimension(300, super.getPreferredSize().height); }
        };
        c.setLayout(new RtlBoxLayout(c, BoxLayout.Y_AXIS));
        c.setBorder(BorderFactory.createEmptyBorder(22, 22, 22, 22));
        c.add(ApptParts.label(I18n.t("Actions"), Theme.font(Font.BOLD, 17), Theme.DARK));
        c.add(Box.createVerticalStrut(6));
        String hint = switch (s) {
            case PENDING -> I18n.t("Cette demande attend votre décision.");
            case CONFIRMED -> I18n.t("Le rendez-vous est confirmé. Vous pouvez le reporter ou le marquer terminé.");
            case IN_PROGRESS -> I18n.t("Le rendez-vous est en cours.");
            case DONE -> I18n.t("Ce rendez-vous est terminé.");
            case CANCELLED -> I18n.t("Ce rendez-vous a été annulé.");
            case ABSENT -> I18n.t("L'étudiant ne s'est pas présenté.");
        };
        c.add(ApptParts.para(hint, Theme.font(Font.PLAIN, 13), Theme.MUTED, 256));
        c.add(Box.createVerticalStrut(16));

        List<JButton> main = new ArrayList<>();
        if (pending) {
            JButton confirm = Buttons.primary(I18n.t("Confirmer"));
            confirm.addActionListener(e -> changeStatus(confirm, AppointmentStatus.CONFIRMED, I18n.t("Rendez-vous confirmé.")));
            main.add(confirm);
        }
        if (canFinish) {
            JButton done = s == AppointmentStatus.CONFIRMED && !pending ? Buttons.primary(I18n.t("Marquer terminé"))
                                                                         : Buttons.secondary(I18n.t("Marquer terminé"));
            done.addActionListener(e -> changeStatus(done, AppointmentStatus.DONE, I18n.t("Rendez-vous marqué comme terminé.")));
            main.add(done);
        }
        if (open) {
            JButton postpone = Buttons.secondary(I18n.t("Reporter"));
            postpone.setEnabled(!postponeCard.isVisible());
            postpone.addActionListener(e -> openPostpone());
            postponeButton = postpone;
            main.add(postpone);
        }
        for (JButton b : main) {
            b.setAlignmentX(Component.LEFT_ALIGNMENT);
            b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
            b.setPreferredSize(new Dimension(256, 44));
            c.add(b);
            c.add(Box.createVerticalStrut(10));
        }
        if (main.isEmpty()) {
            c.add(ApptParts.para(I18n.t("Aucune action n'est possible pour ce rendez-vous."), Theme.font(Font.PLAIN, 13), Theme.DARK, 256));
        }
        c.add(Box.createVerticalGlue());
        if (open) {
            c.add(Box.createVerticalStrut(6));
            c.add(line());
            c.add(Box.createVerticalStrut(12));
            JButton refuse = new JButton(pending ? I18n.t("Refuser") : I18n.t("Annuler le rendez-vous"));
            refuse.setFont(Theme.font(Font.BOLD, 14));
            refuse.setForeground(RED);
            refuse.setFocusPainted(false);
            refuse.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            refuse.putClientProperty("FlatLaf.style", "borderWidth: 0; arc: 12; background: " + hex(Theme.SURFACE)
                    + "; hoverBackground: " + hex(Theme.ERROR_BG) + "; pressedBackground: " + hex(Theme.ERROR_BG));
            refuse.setAlignmentX(Component.LEFT_ALIGNMENT);
            refuse.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
            refuse.addActionListener(e -> {
                String q = pending ? I18n.t("Refuser ce rendez-vous ? L'étudiant verra qu'il est annulé.")
                                   : I18n.t("Annuler ce rendez-vous ?");
                if (JOptionPane.showConfirmDialog(this, q, I18n.t("Confirmation"), JOptionPane.YES_NO_OPTION)
                        == JOptionPane.YES_OPTION) {
                    changeStatus(refuse, AppointmentStatus.CANCELLED, pending ? I18n.t("Rendez-vous refusé.") : I18n.t("Rendez-vous annulé."));
                }
            });
            c.add(refuse);
        }
        return c;
    }

    private static String hex(Color c) { return String.format("#%06X", c.getRGB() & 0xFFFFFF); }

    /** Buttons side by side with an exact gap, without the extra margin FlowLayout adds at the ends. */
    private static JPanel rowOf(int gap, JButton... buttons) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.LINE_AXIS));
        for (int i = 0; i < buttons.length; i++) {
            if (i > 0) p.add(Box.createHorizontalStrut(gap));
            buttons[i].setMaximumSize(buttons[i].getPreferredSize());
            buttons[i].setMinimumSize(buttons[i].getPreferredSize());
            p.add(buttons[i]);
        }
        return p;
    }

    // =====================================================================
    // Actions
    // =====================================================================
    private void changeStatus(JButton source, AppointmentStatus newStatus, String okText) {
        final int id = appt.id();
        Feedback.busy(source, true, null);                  // keeps its colour, with a spinner
        new SwingWorker<Appointment, Void>() {
            @Override protected Appointment doInBackground() throws Exception {
                dao.updateStatus(id, newStatus);
                return dao.findById(id);
            }
            @Override protected void done() {
                try {
                    Appointment fresh = get();
                    if (fresh != null) appt = fresh;
                    render();
                    setMessage(okText, false);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("La mise à jour a échoué."), true);
                }
            }
        }.execute();
    }

    // ---------- "Reporter le rendez-vous" inline card ----------
    private RoundedPanel buildPostponeCard() {
        postponeCard.setLayout(new RtlBoxLayout(postponeCard, BoxLayout.Y_AXIS));
        postponeCard.setBorder(BorderFactory.createEmptyBorder(24, 40, 24, 40));
        postponeCard.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel title = new JLabel(I18n.t("Reporter le rendez-vous"));
        title.setFont(Theme.font(Font.BOLD, 20));
        title.setForeground(Theme.DARK);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        postponeCard.add(title);
        postponeCard.add(Box.createVerticalStrut(4));
        postponeCurrent.setFont(Theme.font(Font.PLAIN, 13));
        postponeCurrent.setForeground(Theme.MUTED);
        postponeCurrent.setAlignmentX(Component.LEFT_ALIGNMENT);
        postponeCard.add(postponeCurrent);
        postponeCard.add(Box.createVerticalStrut(16));

        postponeTimes.setFont(Theme.BODY);
        postponeDate.addChangeListener(this::loadFreeTimes);
        JPanel row = new JPanel(new GridLayout(1, 2, 16, 0)) {
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        };
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(field(I18n.t("Nouvelle date"), postponeDate));
        row.add(field(I18n.t("Nouvel horaire"), postponeTimes));
        postponeCard.add(row);
        postponeCard.add(Box.createVerticalStrut(6));

        postponeInfo.setFont(Theme.font(Font.PLAIN, 12));
        postponeInfo.setForeground(Theme.MUTED);
        postponeInfo.setAlignmentX(Component.LEFT_ALIGNMENT);
        postponeCard.add(postponeInfo);
        postponeCard.add(Box.createVerticalStrut(4));
        postponeError.setFont(Theme.font(Font.PLAIN, 13));
        postponeError.setForeground(RED);
        postponeError.setAlignmentX(Component.LEFT_ALIGNMENT);
        postponeCard.add(postponeError);
        postponeCard.add(Box.createVerticalStrut(10));

        JButton cancel = Buttons.secondary(I18n.t("Annuler"));
        for (JButton b : new JButton[]{postponeSave, cancel}) {
            b.setPreferredSize(new Dimension(Math.max(b.getPreferredSize().width, 150), 46));
        }
        postponeSave.addActionListener(e -> submitPostpone());
        cancel.addActionListener(e -> closePostpone());
        JPanel buttons = rowOf(12, postponeSave, cancel);
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        postponeCard.add(buttons);

        postponeCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, postponeCard.getPreferredSize().height));
        postponeCard.setVisible(false);
        return postponeCard;
    }

    private void openPostpone() {
        Appointment a = appt;
        LocalDate today = LocalDate.now();
        postponeCurrent.setText(I18n.t("Actuellement : ") + a.date().format(DATE_LONG()) + I18n.t(" à ") + a.startTime().format(TIME)
                + " (" + a.durationMin() + I18n.t(" min). Choisissez un jour et un horaire encore libres."));
        postponeDate.setDate(a.date().isBefore(today) ? today : a.date());
        postponeError.setText(" ");
        postponeSave.setEnabled(false);
        postponeCard.setVisible(true);
        postponeGap.setVisible(true);
        if (postponeButton != null) postponeButton.setEnabled(false);
        setMessage(" ", false);
        revalidate();
        repaint();
        loadFreeTimes();
        SwingUtilities.invokeLater(() -> {
            postponeCard.scrollRectToVisible(new Rectangle(0, 0, postponeCard.getWidth(), postponeCard.getHeight()));
            postponeDate.requestFocusInWindow();
        });
    }

    private void closePostpone() {
        postponeCard.setVisible(false);
        postponeGap.setVisible(false);
        render();                                   // re-enables "Reporter" when the status still allows it
        revalidate();
        repaint();
    }

    /** Loads the free start times of the chosen day in the background (never on the interface thread). */
    private void loadFreeTimes() {
        final Appointment a = appt;
        final LocalDate day = postponeDate.getDate();
        final int request = ++timesRequest;
        postponeTimes.removeAllItems();
        postponeSave.setEnabled(false);
        postponeError.setText(" ");
        if (day == null) {
            postponeInfo.setText(I18n.t("Choisissez une date."));
            return;
        }
        postponeInfo.setText(I18n.t("Recherche des horaires libres…"));
        new SwingWorker<List<LocalTime>, Void>() {
            @Override protected List<LocalTime> doInBackground() throws Exception {
                return availDao.findFreeTimes(a.serviceId(), day, a.durationMin());
            }
            @Override protected void done() {
                if (request != timesRequest) return;       // the manager already picked another day
                try {
                    List<LocalTime> free = get();
                    for (LocalTime t : free) postponeTimes.addItem(t.format(TIME));
                    postponeInfo.setText(free.isEmpty()
                            ? I18n.t("Aucun horaire libre ce jour-là : choisissez une autre date.")
                            : free.size() + I18n.t(" horaire(s) libre(s) ce jour-là."));
                    postponeSave.setEnabled(!free.isEmpty());
                } catch (Exception ex) {
                    ex.printStackTrace();
                    postponeInfo.setText(" ");
                    postponeError.setText(I18n.t("Impossible de charger les horaires. Vérifiez la connexion à la base de données."));
                }
            }
        }.execute();
    }

    private void submitPostpone() {
        final Appointment a = appt;
        final LocalDate newDate = postponeDate.getDate();
        Object item = postponeTimes.getSelectedItem();
        if (newDate == null || item == null) {
            postponeError.setText(I18n.t("Choisissez une date et un horaire libres."));
            return;
        }
        final LocalTime newTime = LocalTime.parse((String) item);
        if (newDate.equals(a.date()) && newTime.equals(a.startTime())) {
            postponeError.setText(I18n.t("C'est déjà la date et l'heure actuelles du rendez-vous."));
            return;
        }
        postponeSave.setEnabled(false);
        postponeError.setText(" ");
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws Exception {
                if (dao.isSlotTaken(a.serviceId(), newDate, newTime)) return I18n.t("Cet horaire vient d'être pris. Choisissez-en un autre.");
                try {
                    if (dao.reschedule(a.id(), newDate, newTime) == 0) return I18n.t("Ce rendez-vous ne peut plus être reporté.");
                } catch (BookingRuleException rule) {
                    return rule.getMessage();                 // full window, time just taken…
                }
                appt = dao.findById(a.id());
                return null;
            }
            @Override protected void done() {
                postponeSave.setEnabled(true);
                try {
                    String error = get();
                    if (error != null) {
                        postponeError.setText(error);
                        loadFreeTimes();                      // refresh the list: the taken time disappears
                        return;
                    }
                    closePostpone();
                    setMessage(I18n.t("Rendez-vous reporté au ") + newDate.format(DATE_LONG()) + I18n.t(" à ") + newTime.format(TIME) + ".", false);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    postponeError.setText(I18n.t("Le report a échoué. Vérifiez la connexion à la base de données."));
                }
            }
        }.execute();
    }

    // =====================================================================
    // Helpers
    // =====================================================================
    private static JPanel field(String title, JComponent input) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.add(small(title));
        p.add(Box.createVerticalStrut(6));
        input.setAlignmentX(Component.LEFT_ALIGNMENT);
        input.setPreferredSize(new Dimension(100, 42));
        input.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        p.add(input);
        return p;
    }

    private static JLabel small(String text) {
        JLabel l = new JLabel(text);
        l.setFont(Theme.font(Font.BOLD, 13));
        l.setForeground(Theme.DARK);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private void setMessage(String text, boolean error) {
        message.setText(text);
        Feedback.fadeIn(message, error ? RED : Theme.SUCCESS);
    }
}