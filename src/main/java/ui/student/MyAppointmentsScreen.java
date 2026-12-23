package ui.student;

import ui.common.Feedback;
import model.Rating;
import dao.RatingDao;
import dao.WaitingListDao;
import ui.common.RatingDialog;
import ui.common.RtlBoxLayout;
import ui.common.RoundedPanel;
import ui.common.I18n;
import dao.AppointmentDao;
import model.Appointment;
import model.Service;
import model.ServiceRules;
import dao.ServiceDao;
import dao.ServiceSettingsDao;
import model.AppointmentStatus;
import model.User;
import ui.common.Buttons;
import ui.common.PageHeader;
import ui.common.SelectionBar;
import ui.common.TableStyle;
import ui.common.ServiceIcon;
import ui.common.Theme;
import ui.common.AppointmentViews;
import ui.common.Tick;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.KeyStroke;
import javax.swing.SwingWorker;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagLayout;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Student page "Mes rendez-vous": filters, then the list with a check box on each row.
 * Checking one or more rows shows a dark bar with "Annuler (n)" (only the ones still cancellable count)
 * and "Désélectionner". The header check box selects every row shown.
 * Keyboard: arrows move between rows, Space checks the current row, Ctrl/Cmd+A checks all.
 */
public class MyAppointmentsScreen extends JPanel {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final Color RED = Theme.ERROR;
    private static String[] COLUMNS() { return new String[]{I18n.t(""), I18n.t("Référence"), I18n.t("Service"), I18n.t("Date"), I18n.t("Heure"), I18n.t("Motif"), I18n.t("Statut")}; }   // translated each time (language can change)
    private static final int CHECK_COLUMN = 0;

    private enum Filter {
        ALL("Tous"), UPCOMING("À venir"), PAST("Passés"), CANCELLED("Annulés");
        private final String frLabel;
        String label() { return I18n.t(frLabel); }
        Filter(String label) { this.frLabel = label; }
    }

    private final User user;
    private final AppointmentDao dao = new AppointmentDao();
    private List<Appointment> data = new ArrayList<>();
    private List<Appointment> visible = new ArrayList<>();
    private Filter filter = Filter.ALL;
    private final Set<Integer> selectedIds = new HashSet<>();   // ids of the checked appointments
    private Boolean dateAscending;                              // null = order of the database; set by the Date header
    private int hoverRow = -1;

    private final DefaultTableModel model = new DefaultTableModel(COLUMNS(), 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };

    /** A table that tints the checked rows (Swing's own row highlight is not used). */
    private final JTable table = new JTable(model) {
        @Override public Component prepareRenderer(TableCellRenderer r, int row, int col) {
            if (r instanceof DefaultTableCellRenderer d) d.setBackground(null);   // forget the last tint
            Component c = super.prepareRenderer(r, row, col);
            if (row < visible.size() && selectedIds.contains(visible.get(row).id())) c.setBackground(Theme.PEACH);
            return c;
        }
    };

    private final Map<Filter, JButton> filterButtons = new EnumMap<>(Filter.class);
    private final JLabel emptyNote = new JLabel(" ");
    private final NextAppointmentCard nextCard = new NextAppointmentCard(this::showDetails);
    private final JLabel message = new JLabel(" ");
    private AppointmentViews views;                   // Liste | Cartes | Calendrier

    // bulk bar (shown while at least one row is checked)
    private final JButton bulkCancel = Buttons.secondary(I18n.t("Annuler"));
    private final JButton bulkClear = Buttons.secondary(I18n.t("Désélectionner"));
    private final SelectionBar selectionBar = new SelectionBar(
            I18n.t("Cochez un ou plusieurs rendez-vous pour les annuler en une fois."), bulkCancel, bulkClear);

    public MyAppointmentsScreen(User user) { this(user, null); }

    /** @param bookOn starts a booking on a day clicked in the calendar view (null: the calendar only shows) */
    public MyAppointmentsScreen(User user, java.util.function.Consumer<java.time.LocalDate> bookOn) {
        this.user = user;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        add(new PageHeader(I18n.t("Espace étudiant / Mes rendez-vous"), I18n.t("Mes rendez-vous"),
                I18n.t("Consultez vos rendez-vous et annulez ceux qui ne sont plus nécessaires.")));
        add(Box.createVerticalStrut(22));
        add(nextCard);                                    // the next appointment, big (USTO-Pay's balance card)
        add(Box.createVerticalStrut(18));
        notices.setOpaque(false);
        notices.setLayout(new RtlBoxLayout(notices, BoxLayout.Y_AXIS));
        notices.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(notices);
        add(Box.createVerticalStrut(8));
        buildBulkBar();                                   // the selection strip lives inside the table card
        views = new AppointmentViews("student", tableCard(), this::showDetails, false,
                AppointmentViews.Kind.LIST, AppointmentViews.Kind.CARDS, AppointmentViews.Kind.MONTH);
        if (bookOn != null) views.onPickDay(bookOn);
        add(toolbar());
        add(Box.createVerticalStrut(16));
        add(views);                                       // the table, or the same appointments as cards / a month
        add(Box.createVerticalStrut(8));

        emptyNote.setFont(Theme.font(Font.PLAIN, 13));
        emptyNote.setForeground(Theme.MUTED);
        emptyNote.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(emptyNote);
        message.setFont(Theme.font(Font.PLAIN, 13));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(message);

        reload();
    }

    // ---------- Filters ----------
    private JPanel toolbar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setAlignmentX(Component.LEFT_ALIGNMENT);
        bar.setPreferredSize(new Dimension(100, 46));
        bar.setMinimumSize(new Dimension(0, 46));
        bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));

        // Apple's segmented control: a grey track, the chosen filter on a raised white pill
        JPanel filters = new JPanel() {
            @Override protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Theme.isDark() ? Theme.SOFT : Theme.NEUTRAL_BG);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                g2.dispose();
            }
        };
        filters.setOpaque(false);
        filters.setLayout(new BoxLayout(filters, BoxLayout.LINE_AXIS));
        filters.setBorder(BorderFactory.createEmptyBorder(3, 3, 3, 3));
        for (Filter f : Filter.values()) {
            JButton b = new JButton(f.label()) {
                private final Feedback.Press press = new Feedback.Press(this, 0.96);
                { addMouseListener(press.listener()); }

                @Override public void paint(java.awt.Graphics g) {
                    java.awt.Graphics2D g2 = press.scaled(g);
                    super.paint(g2);
                    g2.dispose();
                }
            };
            b.setFont(Theme.font(Font.BOLD, 13));
            b.setFocusPainted(false);
            b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            b.putClientProperty("FlatLaf.style", "borderWidth: 0; arc: 9; focusWidth: 0; innerFocusWidth: 1");
            b.setPreferredSize(new Dimension(b.getPreferredSize().width + 28, 32));
            b.setMaximumSize(b.getPreferredSize());
            b.addActionListener(e -> {
                filter = f;
                restyleFilters();
                fillTable();
            });
            filterButtons.put(f, b);
            filters.add(b);
        }
        restyleFilters();
        filters.setMaximumSize(filters.getPreferredSize());
        JPanel holder = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.LEADING, 0, 4));
        holder.setOpaque(false);
        holder.add(filters);
        bar.add(holder, BorderLayout.LINE_START);
        JPanel right = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.TRAILING, 0, 5));
        right.setOpaque(false);
        right.add(views.switcher());
        bar.add(right, BorderLayout.LINE_END);
        return bar;
    }

    private void restyleFilters() {
        for (Map.Entry<Filter, JButton> e : filterButtons.entrySet()) {
            boolean on = e.getKey() == filter;
            e.getValue().setBackground(on ? (Theme.isDark() ? new Color(0x636366) : Theme.SURFACE)
                                          : (Theme.isDark() ? Theme.SOFT : Theme.NEUTRAL_BG));
            e.getValue().setForeground(on ? Theme.DARK : Theme.MUTED);
            e.getValue().getAccessibleContext().setAccessibleDescription(on ? I18n.t("sélectionné") : null);
        }
    }

    // ---------- Bulk bar ----------
    /** The shared bar above the table (its space is always reserved, see SelectionBar). */
    private JPanel buildBulkBar() {
        bulkCancel.addActionListener(e -> cancelChecked());
        bulkClear.addActionListener(e -> {
            selectedIds.clear();
            updateSelection();
        });
        return selectionBar;
    }

    // ---------- Table ----------
    private JPanel tableCard() {
        TableStyle.apply(table);
        table.setRowSelectionAllowed(false);              // the check boxes are the selection
        table.getColumnModel().getColumn(CHECK_COLUMN).setCellRenderer(new CheckCell());
        table.getColumnModel().getColumn(CHECK_COLUMN).setHeaderRenderer(new CheckHeader());
        table.getColumnModel().getColumn(1).setCellRenderer(new TableStyle.TextCell(false));
        table.getColumnModel().getColumn(2).setCellRenderer(new TableStyle.TextCell(true) {      // icon + service name
            @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) {
                super.getTableCellRendererComponent(t, v, sel, foc, r, c);
                if (v != null) setText(I18n.data(v.toString()));        // shown translated, kept in French for the icon
                setIcon(v == null || r >= visible.size() ? null : ServiceIcon.forService(visible.get(r).serviceId(), v.toString(), 18, null));
                setIconTextGap(8);
                return this;
            }
        });
        for (int i = 3; i <= 5; i++) table.getColumnModel().getColumn(i).setCellRenderer(new TableStyle.TextCell(false));
        table.getColumnModel().getColumn(6).setCellRenderer(new TableStyle.StatusCell());
        int[] widths = {56, 110, 200, 110, 80, 220, 150};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        table.getColumnModel().getColumn(CHECK_COLUMN).setMinWidth(56);
        table.getColumnModel().getColumn(CHECK_COLUMN).setMaxWidth(56);
        table.getColumnModel().getColumn(CHECK_COLUMN).setResizable(false);
        table.getAccessibleContext().setAccessibleName(I18n.t("Mes rendez-vous. Espace pour cocher une ligne, Ctrl+A pour tout cocher."));

        // mouse: the check box column checks / unchecks; anywhere else on the row opens its details
        table.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                int row = table.rowAtPoint(e.getPoint());
                if (row < 0 || row >= visible.size()) return;
                if (table.columnAtPoint(e.getPoint()) == CHECK_COLUMN) toggleRow(row);
                else showDetails(visible.get(row));
            }
            @Override public void mouseExited(MouseEvent e) { setHover(currentRow()); }
        });
        table.addMouseMotionListener(new MouseMotionAdapter() {
            @Override public void mouseMoved(MouseEvent e) { setHover(table.rowAtPoint(e.getPoint())); }
        });
        // header check box = check / uncheck every row shown
        table.getTableHeader().addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (table.getTableHeader().columnAtPoint(e.getPoint()) == CHECK_COLUMN) toggleAll();
            }
        });

        // keyboard: arrows move the current row (shown with the hover halo), Space checks it, Ctrl/Cmd+A checks all
        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) setHover(currentRow());
        });
        table.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0), "toggleRow");
        table.getActionMap().put("toggleRow", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                int row = currentRow();
                if (row >= 0 && row < visible.size()) toggleRow(row);
            }
        });
        // Enter opens the details of the current row
        table.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "details");
        table.getActionMap().put("details", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                int row = currentRow();
                if (row >= 0 && row < visible.size()) showDetails(visible.get(row));
            }
        });
        // the Date header sorts: oldest first, then newest first, and so on
        TableStyle.sortable(table, 3, () -> dateAscending, () -> {
            dateAscending = dateAscending == null || !dateAscending;
            fillTable();
        });
        int menuKey = java.awt.Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        table.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_A, menuKey), "toggleAll");
        table.getActionMap().put("toggleAll", new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { toggleAll(); }
        });

        RoundedPanel card = TableStyle.card(table);
        selectionBar.attachTo(card);
        return card;
    }

    private int currentRow() { return table.getSelectionModel().getLeadSelectionIndex(); }

    private void setHover(int row) {
        if (row == hoverRow) return;
        hoverRow = row;
        table.repaint();
    }

    // ---------- Check boxes ----------
    /** Check box drawn in each row of the first column. */
    private class CheckCell implements TableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean foc, int r, int c) {
            boolean on = r < visible.size() && selectedIds.contains(visible.get(r).id());
            JPanel p = new JPanel(new GridBagLayout());
            p.setOpaque(true);
            p.setBackground(on ? Theme.PEACH : t.getBackground());
            p.add(new Tick(on ? Tick.ON : Tick.OFF, r == hoverRow, false));
            return p;
        }
    }

    /** "Select all" check box in the header: empty, dash (some checked) or tick (all checked). */
    private class CheckHeader implements TableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean foc, int r, int c) {
            int checked = checked().size();
            int state = checked == 0 ? Tick.OFF : (checked >= visible.size() ? Tick.ON : Tick.SOME);
            JPanel p = new JPanel(new GridBagLayout());
            p.setOpaque(true);
            p.setBackground(Theme.SURFACE);                    // same quiet header as the other columns
            p.setBorder(javax.swing.BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));
            p.add(new Tick(state, false, false));
            return p;
        }
    }

    private void toggleRow(int row) {
        int id = visible.get(row).id();
        if (!selectedIds.remove(id)) selectedIds.add(id);
        updateSelection();
    }

    private void toggleAll() {
        if (visible.isEmpty()) return;
        if (checked().size() >= visible.size()) {
            selectedIds.clear();
        } else {
            for (Appointment a : visible) selectedIds.add(a.id());
        }
        updateSelection();
    }

    private List<Appointment> checked() {
        return visible.stream().filter(a -> selectedIds.contains(a.id())).toList();
    }

    /** Refreshes the bulk bar and the table after the check boxes changed. */
    private void updateSelection() {
        List<Appointment> sel = checked();
        int n = sel.size();
        long cancellable = sel.stream().filter(MyAppointmentsScreen::cancellable).count();

        selectionBar.update(n, n + (n > 1 ? I18n.t(" rendez-vous sélectionnés") : I18n.t(" rendez-vous sélectionné")));
        bulkCancel.setText(I18n.t("Annuler (") + cancellable + ")");
        bulkCancel.setEnabled(cancellable > 0);
        SelectionBar.resize(bulkCancel);
        bulkCancel.setToolTipText(cancellable < n
                ? (n - cancellable) + I18n.t(" rendez-vous ne peuvent plus être annulés (passés, terminés ou déjà annulés).")
                : null);
        revalidate();
        repaint();
        table.repaint();
        table.getTableHeader().repaint();
    }

    // ---------- Rules ----------
    /** An appointment can be cancelled while PENDING or CONFIRMED and still in the future. */
    private static boolean cancellable(Appointment a) {
        boolean open = a.status() == AppointmentStatus.PENDING || a.status() == AppointmentStatus.CONFIRMED;
        return open && LocalDateTime.of(a.date(), a.startTime()).isAfter(LocalDateTime.now());
    }

    private boolean matches(Appointment a) {
        boolean cancelled = a.status() == AppointmentStatus.CANCELLED;
        boolean upcoming = cancellable(a);
        return switch (filter) {
            case ALL -> true;
            case UPCOMING -> upcoming;
            case PAST -> !cancelled && !upcoming;
            case CANCELLED -> cancelled;
        };
    }

    // ---------- Data ----------
    /** Above the list: finished appointments still to rate, and the waiting lists the student is in. */
    private final JPanel notices = new JPanel();
    private List<Integer> unrated = List.of();
    private List<WaitingListDao.Entry> waiting = List.of();

    private void reload() {
        new SwingWorker<List<Appointment>, Void>() {
            @Override protected List<Appointment> doInBackground() throws Exception {
                try {
                    unrated = new RatingDao().unrated(user.id());
                    waiting = new WaitingListDao().mine(user.id());
                } catch (java.sql.SQLException ex) {           // tables missing (features_v3.sql not run): no notices
                    System.err.println("Notices not loaded: " + ex.getMessage());
                }
                return dao.findByStudent(user.id());
            }
            @Override protected void done() {
                try {
                    data = get();
                    nextCard.show(NextAppointmentCard.next(data));
                    fillNotices();
                    fillTable();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("Impossible de charger vos rendez-vous."), true);
                }
            }
        }.execute();
    }

    private void fillNotices() {
        notices.removeAll();
        if (!unrated.isEmpty()) {
            int id = unrated.get(0);
            String text = unrated.size() == 1 ? I18n.t("Un rendez-vous terminé attend votre avis.")
                    : I18n.f("{0} rendez-vous terminés attendent votre avis.", unrated.size());
            JButton rate = Buttons.secondary(I18n.t("Donner mon avis"));
            rate.addActionListener(e -> RatingDialog.open(this, user, id, () -> {
                setMessage(I18n.t("Merci ! Votre avis a été transmis au service."), false);
                reload();
            }));
            notices.add(notice(text, Theme.HIGHLIGHT, rate));
        }
        java.time.format.DateTimeFormatter day = I18n.date("EEEE d MMMM");
        for (WaitingListDao.Entry w : waiting) {
            String when = w.date().format(day);
            String text = WaitingListDao.NOTIFIED.equals(w.status())
                    ? I18n.f("Liste d'attente : une place s'est libérée le {0} ({1}). Réservez-la vite.", when, I18n.data(w.serviceName()))
                    : I18n.f("Liste d'attente : {0}, {1}. Vous êtes en position {2}.", I18n.data(w.serviceName()), when, w.position());
            JButton leave = Buttons.secondary(I18n.t("Quitter la liste"));
            leave.addActionListener(e -> new SwingWorker<Integer, Void>() {
                @Override protected Integer doInBackground() throws Exception {
                    return new WaitingListDao().leave(user.id(), w.serviceId(), w.date());
                }
                @Override protected void done() {
                    setMessage(I18n.t("Vous avez quitté la liste d'attente."), false);
                    reload();
                }
            }.execute());
            notices.add(notice(text, WaitingListDao.NOTIFIED.equals(w.status()) ? Theme.SUCCESS_BG : Theme.SOFT, leave));
        }
        notices.revalidate();
        notices.repaint();
    }

    private JComponent notice(String text, Color bg, JButton action) {
        RoundedPanel box = new RoundedPanel(12, bg, Theme.BORDER);
        box.setLayout(new BorderLayout(12, 0));
        box.setBorder(BorderFactory.createEmptyBorder(8, 14, 8, 10));
        box.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel l = new JLabel(text);
        l.setFont(Theme.font(Font.PLAIN, 14));
        l.setForeground(Theme.DARK);
        box.add(l, BorderLayout.CENTER);
        box.add(action, BorderLayout.LINE_END);
        box.setMaximumSize(new Dimension(Integer.MAX_VALUE, box.getPreferredSize().height));
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);
        wrap.setAlignmentX(Component.LEFT_ALIGNMENT);
        wrap.setBorder(BorderFactory.createEmptyBorder(0, 0, 8, 0));
        wrap.add(box);
        wrap.setMaximumSize(new Dimension(Integer.MAX_VALUE, box.getPreferredSize().height + 8));
        return wrap;
    }

    private void fillTable() {
        visible = new ArrayList<>();
        for (Appointment a : data) if (matches(a)) visible.add(a);
        if (dateAscending != null) {
            java.util.Comparator<Appointment> byDate = java.util.Comparator.comparing(Appointment::date).thenComparing(Appointment::startTime);
            visible.sort(dateAscending ? byDate : byDate.reversed());
        }

        // a row that is no longer shown can no longer be checked
        Set<Integer> shownIds = new HashSet<>();
        for (Appointment a : visible) shownIds.add(a.id());
        selectedIds.retainAll(shownIds);

        model.setRowCount(0);
        for (Appointment a : visible) {
            model.addRow(new Object[]{"", a.reference(), a.serviceName(), a.date().format(DATE),
                    a.startTime().format(TIME), a.reason(), a.status()});
        }
        emptyNote.setText(visible.isEmpty()
                ? I18n.t("Aucun rendez-vous à afficher dans cette catégorie. Utilisez « Prendre rendez-vous » dans le menu.")
                : " ");
        views.setAppointments(visible);
        updateSelection();
    }

    // ---------- Details of one appointment ----------
    /** A window with everything about the appointment, and "Annuler ce rendez-vous" while it can be cancelled. */
    private void showDetails(Appointment a) {
        new SwingWorker<Object[], Void>() {
            @Override protected Object[] doInBackground() throws Exception {
                return new Object[]{new ServiceDao().findById(a.serviceId()), new ServiceSettingsDao().rules(a.serviceId()),
                        a.status() == AppointmentStatus.DONE ? new RatingDao().forAppointment(a.id()) : null};
            }
            @Override protected void done() {
                Service service = null;
                ServiceRules rules = null;
                Rating given = null;
                try {
                    Object[] r = get();
                    service = (Service) r[0];
                    rules = (ServiceRules) r[1];
                    given = (Rating) r[2];
                } catch (Exception ex) {
                    ex.printStackTrace();                       // the window still opens, without place and instructions
                }
                AppointmentDetails.show(MyAppointmentsScreen.this, a, service, rules,
                        cancellable(a) ? () -> {
                            selectedIds.clear();
                            selectedIds.add(a.id());
                            updateSelection();
                            cancelChecked();
                        } : null, given, () -> {
                            setMessage(I18n.t("Merci ! Votre avis a été transmis au service."), false);
                            reload();
                        });
            }
        }.execute();
    }

    /** Cancels every checked appointment that can still be cancelled; the others are skipped and counted. */
    private void cancelChecked() {
        List<Appointment> sel = checked();
        List<Appointment> ok = sel.stream().filter(MyAppointmentsScreen::cancellable).toList();
        if (ok.isEmpty()) return;

        StringBuilder q = new StringBuilder(ok.size() > 1
                ? I18n.t("Annuler ces ") + ok.size() + I18n.t(" rendez-vous ?\n") : I18n.t("Annuler ce rendez-vous ?\n"));
        for (Appointment a : ok.subList(0, Math.min(ok.size(), 6))) {
            q.append("\n• ").append(a.reference()).append(" · ").append(a.serviceName()).append(" · ")
             .append(a.date().format(DATE)).append(I18n.t(" à ")).append(a.startTime().format(TIME));
        }
        if (ok.size() > 6) q.append(I18n.t("\n• … et ")).append(ok.size() - 6).append(I18n.t(" autre(s)"));
        if (JOptionPane.showConfirmDialog(this, q.toString(), I18n.t("Confirmation"), JOptionPane.YES_NO_OPTION)
                != JOptionPane.YES_OPTION) return;

        final int skipped = sel.size() - ok.size();
        bulkCancel.setEnabled(false);
        final StringBuilder refused = new StringBuilder();     // the service's cancellation deadline said no
        new SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() throws Exception {
                int done = 0;
                for (Appointment a : ok) {
                    try {
                        done += dao.cancelByStudent(a.id(), user.id());
                    } catch (dao.BookingRuleException rule) {
                        if (refused.length() == 0) refused.append(rule.getMessage());
                    }
                }
                return done;
            }
            @Override protected void done() {
                try {
                    int done = get();
                    String text = done == 0 ? I18n.t("Aucun rendez-vous n'a pu être annulé.")
                            : done + I18n.t(" rendez-vous annulé") + (done > 1 ? "s." : ".");
                    if (skipped > 0) text += " " + skipped + I18n.t(" ignoré") + (skipped > 1 ? "s" : "") + I18n.t(" (passé, terminé ou déjà annulé).");
                    if (refused.length() > 0) text = (done == 0 ? "" : text + " ") + refused;
                    setMessage(text, done == 0);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("L'annulation a échoué."), true);
                }
                selectedIds.clear();
                reload();
            }
        }.execute();
    }

    private void setMessage(String text, boolean error) {
        message.setText(text);
        message.setForeground(error ? RED : Theme.SUCCESS);
    }
}
