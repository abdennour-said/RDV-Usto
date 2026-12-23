package ui.manager;

import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.AppointmentDao;
import dao.BookingRuleException;
import dao.AvailabilityDao;
import model.Appointment;
import model.AppointmentStatus;
import model.Availability;
import ui.common.FitPanel;
import ui.common.Buttons;
import ui.common.DatePickerField;
import ui.common.PageHeader;
import ui.common.RoundedPanel;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.SwingConstants;
import java.awt.BasicStroke;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Rectangle;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Manager "Gestion des disponibilités": one full week, Sunday to Saturday, as a calendar
 * ({@link WeekTimeline}): each window sits at its real time, coloured by how full it is. Above it, a
 * summary of the week (windows, places offered, places booked, open days); under it, a legend.
 * The manager can open windows on any day, week-ends included: with "+ Ajouter un créneau" or by
 * clicking an empty hour. Click a window to block, reopen or delete it. New windows are created in an
 * inline card ("Créer un créneau") shown under the week card.
 */
public class AvailabilitiesScreen extends JPanel {
    private static final Color RED = Theme.ERROR;
    private static final Color RED_BG = Theme.ERROR_BG;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static DateTimeFormatter DAY_NAME() { return I18n.date("EEEE"); }
    private static DateTimeFormatter LONG_DAY() { return I18n.date("EEEE d MMMM yyyy"); }
    private static final int DAYS = 7;
    private static final DayOfWeek FIRST_DAY = DayOfWeek.SUNDAY;

    private record Loaded(List<Availability> windows, List<Appointment> appointments, java.util.Map<LocalDate, String> closed) {}

    private final AvailabilityDao availDao = new AvailabilityDao();
    private final AppointmentDao apptDao = new AppointmentDao();
    private final Integer serviceId;

    private LocalDate weekStart = weekOf(LocalDate.now());
    private List<Availability> windows = new ArrayList<>();
    private List<Appointment> appointments = new ArrayList<>();

    private final JLabel weekTitle = new JLabel(" ");
    private final JPanel summary = new FitPanel(new GridLayout(1, 4, 12, 0));
    private WeekTimeline timeline;
    private final JLabel message = new JLabel(" ");

    // inline "Créer un créneau" card
    private final RoundedPanel form = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
    private final Component formGap = Box.createVerticalStrut(24);
    private final DatePickerField formDate = new DatePickerField(LocalDate.now(), false);
    private final JComboBox<String> formStart = new JComboBox<>(timeChoices());
    private final JComboBox<String> formEnd = new JComboBox<>(timeChoices());
    private final JSpinner formCapacity = new JSpinner(new SpinnerNumberModel(1, 1, 50, 1));
    private final JLabel formError = new JLabel(" ");
    private final JButton formSave = Buttons.primary(I18n.t("Enregistrer le créneau"));
    private JButton addButton;

    public AvailabilitiesScreen(Integer serviceId) {
        this.serviceId = serviceId;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        add(new PageHeader(Crumbs.t("Mon service / Disponibilités"), I18n.t("Gestion des disponibilités"),
                I18n.t("Organisez les créneaux et la capacité du service.")));
        add(Box.createVerticalStrut(24));

        if (serviceId == null) {
            JLabel l = new JLabel(I18n.t("Aucun service n'est associé à ce compte."));
            l.setFont(Theme.BODY);
            l.setForeground(Theme.MUTED);
            l.setAlignmentX(Component.LEFT_ALIGNMENT);
            add(l);
            add(Box.createVerticalGlue());
            return;
        }

        add(weekCard());
        add(Box.createVerticalStrut(16));
        summary.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(summary);
        add(Box.createVerticalStrut(16));
        add(buildForm());
        add(formGap);
        formGap.setVisible(false);
        add(timelineCard());
        add(Box.createVerticalStrut(12));
        add(legend());
        add(Box.createVerticalStrut(10));

        message.setFont(Theme.font(Font.PLAIN, 13));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(message);

        reload();
    }

    /** The first day (Sunday) of the week that contains {@code d}. */
    private static LocalDate weekOf(LocalDate d) {
        return d.with(TemporalAdjusters.previousOrSame(FIRST_DAY));
    }

    // =====================================================================
    // Header card: week title, week arrows, "+ Ajouter un créneau"
    // =====================================================================
    private RoundedPanel weekCard() {
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new BorderLayout(16, 0));
        card.setBorder(BorderFactory.createEmptyBorder(24, 28, 24, 28));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        weekTitle.setFont(Theme.font(Font.BOLD, 22));
        weekTitle.setForeground(Theme.DARK);

        JButton prev = Buttons.secondary("‹");
        JButton next = Buttons.secondary("›");
        for (JButton b : new JButton[]{prev, next}) {
            b.setFont(Theme.font(Font.BOLD, 18));
            b.setPreferredSize(new Dimension(44, 44));
        }
        prev.setToolTipText(I18n.t("Semaine précédente"));
        next.setToolTipText(I18n.t("Semaine suivante"));
        // the visible text is only a symbol: give screen readers a real name
        prev.getAccessibleContext().setAccessibleName(I18n.t("Semaine précédente"));
        next.getAccessibleContext().setAccessibleName(I18n.t("Semaine suivante"));
        prev.addActionListener(e -> {
            weekStart = weekStart.minusWeeks(1);
            reload();
        });
        next.addActionListener(e -> {
            weekStart = weekStart.plusWeeks(1);
            reload();
        });

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEADING, 14, 0));
        left.setOpaque(false);
        left.add(weekTitle);
        left.add(prev);
        left.add(next);
        card.add(left, BorderLayout.LINE_START);

        JButton add = Buttons.primary(I18n.t("+ Ajouter un créneau"));
        add.setPreferredSize(new Dimension(Math.max(add.getPreferredSize().width, 220), 52));
        add.addActionListener(e -> openForm(null));
        addButton = add;
        JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        right.setOpaque(false);
        right.add(add);
        card.add(right, BorderLayout.LINE_END);

        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    private String weekText() {
        LocalDate end = weekStart.plusDays(DAYS - 1);
        String from = String.format("%02d", weekStart.getDayOfMonth());
        if (weekStart.getMonth() != end.getMonth()) from += " " + weekStart.getMonth().getDisplayName(java.time.format.TextStyle.FULL, I18n.locale());
        if (weekStart.getYear() != end.getYear()) from += " " + weekStart.getYear();
        return I18n.t("Semaine du ") + from + I18n.t(" au ") + String.format("%02d", end.getDayOfMonth()) + " "
                + end.getMonth().getDisplayName(java.time.format.TextStyle.FULL, I18n.locale()) + " " + end.getYear();
    }

    // =====================================================================
    // Summary, calendar, legend
    // =====================================================================
    private void renderWeek() {
        weekTitle.setText(weekText());
        timeline.setWeek(weekStart, windows, this::bookingsIn);
        renderSummary();
    }

    private RoundedPanel timelineCard() {
        timeline = new WeekTimeline(new WeekTimeline.Listener() {
            @Override public void slotClicked(Availability w, Component block) { showMenu(block, w); }
            @Override public void emptyClicked(LocalDate day, LocalTime start) { openForm(day, start); }
        });
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER) {
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        };
        card.setLayout(new BorderLayout());
        card.setBorder(BorderFactory.createEmptyBorder(14, 16, 14, 16));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(timeline, BorderLayout.CENTER);
        return card;
    }

    /** The four figures of the week. */
    private void renderSummary() {
        int count = windows.size(), blocked = 0, offered = 0, taken = 0;
        java.util.Set<LocalDate> openDays = new java.util.HashSet<>();
        for (Availability w : windows) {
            if (w.blocked()) {
                blocked++;
                continue;
            }
            offered += w.capacity();
            taken += bookingsIn(w);
            openDays.add(w.slotDate());
        }
        int pct = offered == 0 ? 0 : Math.round(taken * 100f / offered);
        summary.removeAll();
        summary.add(tile(I18n.t("Créneaux cette semaine"), String.valueOf(count),
                blocked > 0 ? I18n.f("dont {0} bloqué(s)", blocked) : I18n.t("aucun bloqué")));
        summary.add(tile(I18n.t("Places offertes"), String.valueOf(offered), I18n.t("hors créneaux bloqués")));
        summary.add(tile(I18n.t("Places réservées"), String.valueOf(taken), I18n.f("{0} % de remplissage", pct)));
        summary.add(tile(I18n.t("Jours ouverts"), openDays.size() + " / " + DAYS,
                openDays.size() == DAYS ? I18n.t("toute la semaine") : I18n.f("{0} jour(s) sans créneau", DAYS - openDays.size())));
        summary.revalidate();
        summary.repaint();
    }

    private static JComponent tile(String title, String value, String note) {
        RoundedPanel t = new RoundedPanel(14, Theme.SURFACE, Theme.BORDER);
        t.setLayout(new RtlBoxLayout(t, BoxLayout.Y_AXIS));
        t.setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));
        t.add(label(title, Theme.font(Font.PLAIN, 12), Theme.MUTED));
        t.add(Box.createVerticalStrut(4));
        t.add(label(value, Theme.font(Font.BOLD, 24), Theme.DARK));
        t.add(Box.createVerticalStrut(2));
        t.add(label(note, Theme.font(Font.PLAIN, 12), Theme.MUTED));
        t.getAccessibleContext().setAccessibleName(title + " : " + value + ", " + note);
        return t;
    }

    /** What the colours of the calendar mean. */
    private static JComponent legend() {
        JPanel row = new FitPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        Object[][] items = {
                {Theme.SURFACE, Theme.ACCENT, I18n.t("Places libres")},
                {Theme.SUCCESS_BG, Theme.SUCCESS, I18n.t("Se remplit (la moitié ou plus)")},
                {Theme.WARNING_BG, Theme.WARNING, I18n.t("Complet")},
                {Theme.ERROR_BG, Theme.ERROR, I18n.t("Bloqué")}};
        for (Object[] it : items) {
            Color fill = (Color) it[0], line = (Color) it[1];
            JComponent swatch = new JComponent() {
                @Override protected void paintComponent(Graphics g) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(fill);
                    g2.fillRoundRect(0, 2, 18, 14, 5, 5);
                    g2.setColor(Theme.BORDER);
                    g2.drawRoundRect(0, 2, 17, 13, 5, 5);
                    g2.setColor(line);
                    g2.fillRoundRect(getComponentOrientation().isLeftToRight() ? 0 : 14, 2, 4, 14, 3, 3);
                    g2.dispose();
                }
            };
            swatch.setPreferredSize(new Dimension(18, 18));
            row.add(swatch);
            row.add(Box.createHorizontalStrut(6));
            row.add(label((String) it[2], Theme.font(Font.PLAIN, 12), Theme.MUTED));
            row.add(Box.createHorizontalStrut(20));
        }
        row.add(label(I18n.t("Astuce : cliquez sur une heure libre pour y créer un créneau."), Theme.font(Font.ITALIC, 12), Theme.MUTED));
        return row;
    }

    private void showMenu(Component anchor, Availability w) {
        JPopupMenu menu = new JPopupMenu();
        JMenuItem toggle = new JMenuItem(w.blocked() ? I18n.t("Rouvrir ce créneau") : I18n.t("Bloquer ce créneau"));
        toggle.addActionListener(e -> toggle(w));
        JMenuItem delete = new JMenuItem(I18n.t("Supprimer ce créneau"));
        delete.addActionListener(e -> delete(w));
        menu.add(toggle);
        menu.add(delete);
        menu.show(anchor, 8, anchor.getHeight() - 4);
    }

    /** Number of non-cancelled appointments starting inside the window. */
    private int bookingsIn(Availability w) {
        int n = 0;
        for (Appointment a : appointments) {
            if (a.status() != AppointmentStatus.CANCELLED
                    && a.date().equals(w.slotDate())
                    && !a.startTime().isBefore(w.startTime())
                    && a.startTime().isBefore(w.endTime())) {
                n++;
            }
        }
        return n;
    }

    // =====================================================================
    // Data
    // =====================================================================
    private void reload() {
        final LocalDate from = weekStart;
        final LocalDate to = weekStart.plusDays(DAYS - 1);
        new SwingWorker<Loaded, Void>() {
            @Override protected Loaded doInBackground() throws Exception {
                return new Loaded(availDao.findByService(serviceId, from, to), apptDao.findByService(serviceId),
                        dao.BookingRules.closedDays(serviceId, from, to));
            }
            @Override protected void done() {
                try {
                    Loaded l = get();
                    if (!from.equals(weekStart)) return;       // the user already moved to another week
                    windows = l.windows();
                    appointments = l.appointments();
                    renderWeek();
                    timeline.setClosedDays(l.closed());
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("Impossible de charger les créneaux."), true);
                }
            }
        }.execute();
    }

    // =====================================================================
    // Add / block / delete
    // =====================================================================
    // ---------- "Créer un créneau" inline card ----------
    private RoundedPanel buildForm() {
        form.setLayout(new RtlBoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(BorderFactory.createEmptyBorder(22, 28, 20, 28));
        form.setAlignmentX(Component.LEFT_ALIGNMENT);

        form.add(label(I18n.t("Créer un créneau"), Theme.font(Font.BOLD, 18), Theme.DARK));
        form.add(Box.createVerticalStrut(4));
        form.add(label(I18n.t("Choisissez n'importe quel jour, week-end compris. Les étudiants pourront réserver dans cette plage."),
                Theme.font(Font.PLAIN, 13), Theme.MUTED));
        form.add(Box.createVerticalStrut(16));

        formStart.addActionListener(e -> keepEndAfterStart(formStart, formEnd));
        JPanel row = new FitPanel(new GridLayout(1, 4, 16, 0));
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(field(I18n.t("Date"), formDate));
        row.add(field(I18n.t("Début"), formStart));
        row.add(field(I18n.t("Fin"), formEnd));
        row.add(field(I18n.t("Capacité (rendez-vous)"), formCapacity));
        form.add(row);
        form.add(Box.createVerticalStrut(10));

        formError.setFont(Theme.font(Font.PLAIN, 13));
        formError.setForeground(RED);
        formError.setAlignmentX(Component.LEFT_ALIGNMENT);
        form.add(formError);
        form.add(Box.createVerticalStrut(8));

        JButton cancel = Buttons.secondary(I18n.t("Annuler"));
        for (JButton b : new JButton[]{cancel, formSave}) {
            b.setPreferredSize(new Dimension(b.getPreferredSize().width + 8, 42));
        }
        cancel.addActionListener(e -> closeForm());
        formSave.addActionListener(e -> submitForm());
        JPanel buttons = new FitPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        buttons.add(formSave);
        buttons.add(Box.createHorizontalStrut(10));
        buttons.add(cancel);
        form.add(buttons);

        form.setMaximumSize(new Dimension(Integer.MAX_VALUE, form.getPreferredSize().height));
        form.setVisible(false);
        return form;
    }

    /** Shows the card for an empty hour clicked in the calendar: that day, that hour, one hour long. */
    private void openForm(LocalDate day, LocalTime start) {
        openForm(day);
        String s = start.format(TIME);
        formStart.setSelectedItem(s);
        if (!s.equals(formStart.getSelectedItem())) return;     // hour not offered in the list: keep the defaults
        formEnd.setSelectedItem(start.plusHours(1).format(TIME));
    }

    /** Shows the card, prefilled with {@code day} (or the first usable day of the shown week). */
    private void openForm(LocalDate day) {
        LocalDate today = LocalDate.now();
        LocalDate d = day != null ? day : (weekStart.isBefore(today) ? today : weekStart);
        formDate.setDate(d);
        if (!form.isVisible()) {                       // keep the times if the card is already open
            formStart.setSelectedItem("09:00");
            formEnd.setSelectedItem("12:00");
            formCapacity.setValue(1);
        }
        formError.setText(" ");
        formSave.setEnabled(true);
        form.setVisible(true);
        formGap.setVisible(true);
        addButton.setEnabled(false);
        revalidate();
        repaint();
        SwingUtilities.invokeLater(() -> {
            form.scrollRectToVisible(new Rectangle(0, 0, form.getWidth(), form.getHeight()));
            formDate.requestFocusInWindow();
        });
    }

    private void closeForm() {
        form.setVisible(false);
        formGap.setVisible(false);
        addButton.setEnabled(true);
        revalidate();
        repaint();
    }

    private void submitForm() {
        LocalDate d = formDate.getDate();
        LocalTime s = LocalTime.parse((String) formStart.getSelectedItem());
        LocalTime e = LocalTime.parse((String) formEnd.getSelectedItem());
        String problem = null;
        if (d == null) problem = I18n.t("Choisissez une date dans le calendrier.");
        else if (d.isBefore(LocalDate.now())) problem = I18n.t("La date ne peut pas être dans le passé.");
        else if (!e.isAfter(s)) problem = I18n.t("L'heure de fin doit être après l'heure de début.");
        if (problem != null) {
            formError.setText(problem);
            return;
        }
        save(d, s, e, (Integer) formCapacity.getValue());
    }

    private void save(LocalDate d, LocalTime s, LocalTime e, int cap) {
        formSave.setEnabled(false);
        formError.setText(" ");
        new SwingWorker<Boolean, Void>() {
            @Override protected Boolean doInBackground() throws Exception {
                if (availDao.overlaps(serviceId, d, s, e)) return false;
                availDao.add(serviceId, d, s, e, cap);
                return true;
            }
            @Override protected void done() {
                formSave.setEnabled(true);
                try {
                    if (get()) {
                        closeForm();
                        weekStart = weekOf(d);
                        reload();
                        setMessage(I18n.t("Créneau ajouté : ") + d.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")) + ", "
                                + s.format(TIME) + " – " + e.format(TIME) + ".", false);
                    } else {
                        formError.setText(I18n.t("Un créneau existe déjà sur cette plage horaire."));
                    }
                } catch (Exception ex) {
                    if (ex.getCause() instanceof BookingRuleException rule) {     // too short, capacity too high
                        formError.setText(rule.getMessage());
                        return;
                    }
                    ex.printStackTrace();
                    formError.setText(I18n.t("L'ajout a échoué. Vérifiez la connexion à la base de données."));
                }
            }
        }.execute();
    }

    private void toggle(Availability w) {
        boolean newState = !w.blocked();
        int n = bookingsIn(w);
        if (newState && n > 0 && !confirm(I18n.t("Ce créneau contient ") + n + I18n.t(" rendez-vous.\n")
                + I18n.t("Ils ne seront pas annulés, mais plus aucun étudiant ne pourra réserver ici.\nContinuer ?"))) {
            return;
        }
        new SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() throws Exception {
                return availDao.setBlocked(w.id(), serviceId, newState);
            }
            @Override protected void done() {
                try {
                    get();
                    reload();
                    setMessage(newState ? I18n.t("Créneau bloqué.") : I18n.t("Créneau rouvert."), false);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("La mise à jour a échoué."), true);
                }
            }
        }.execute();
    }

    private void delete(Availability w) {
        int n = bookingsIn(w);
        String text = n > 0
                ? I18n.t("Ce créneau contient ") + n + I18n.t(" rendez-vous (ils ne seront pas annulés).\nSupprimer quand même ce créneau ?")
                : I18n.t("Supprimer ce créneau ?");
        if (!confirm(text)) return;
        new SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() throws Exception {
                return availDao.delete(w.id(), serviceId);
            }
            @Override protected void done() {
                try {
                    get();
                    reload();
                    setMessage(I18n.t("Créneau supprimé."), false);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("La suppression a échoué."), true);
                }
            }
        }.execute();
    }

    // =====================================================================
    // Helpers
    // =====================================================================
    private boolean confirm(String text) {
        return JOptionPane.showConfirmDialog(this, text, I18n.t("Confirmation"), JOptionPane.YES_NO_OPTION)
                == JOptionPane.YES_OPTION;
    }

    private static JPanel field(String title, JComponent input) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(label(title, Theme.font(Font.BOLD, 13), Theme.DARK));
        p.add(Box.createVerticalStrut(6));
        input.setAlignmentX(Component.LEFT_ALIGNMENT);
        input.setPreferredSize(new Dimension(100, 42));
        input.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        p.add(input);
        return p;
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /** Times offered in the lists: every 30 minutes from 07:00 to 21:00. */
    private static String[] timeChoices() {
        List<String> list = new ArrayList<>();
        for (LocalTime t = LocalTime.of(7, 0); !t.isAfter(LocalTime.of(21, 0)); t = t.plusMinutes(30)) {
            list.add(t.format(TIME));
        }
        return list.toArray(new String[0]);
    }

    /** If the end is not after the new start, move the end to one hour later. */
    private static void keepEndAfterStart(JComboBox<String> start, JComboBox<String> end) {
        LocalTime s0 = LocalTime.parse((String) start.getSelectedItem());
        LocalTime e0 = LocalTime.parse((String) end.getSelectedItem());
        if (!e0.isAfter(s0)) {
            LocalTime later = s0.plusHours(1);
            if (later.isAfter(s0)) end.setSelectedItem(later.format(TIME));
        }
    }

    private void setMessage(String text, boolean error) {
        message.setText(text);
        message.setForeground(error ? RED : Theme.SUCCESS);
    }
}