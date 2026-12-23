package ui.manager;

import ui.common.ReceiptCheck;
import ui.common.A11y;
import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.AppointmentDao;
import model.Appointment;
import model.AppointmentStatus;
import ui.common.Buttons;
import ui.common.PageHeader;
import ui.common.RoundedPanel;
import ui.common.SelectionBar;
import ui.common.StatusChip;
import ui.common.TableStyle;
import ui.common.Tick;
import ui.common.PersonCell;
import ui.common.Theme;
import ui.common.AppointmentViews;
import ui.common.Feedback;
import dao.AvailabilityDao;
import dao.BookingRuleException;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JRadioButtonMenuItem;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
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
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Manager "Gestion des rendez-vous" (Figma 40:311): the appointments of the manager's service,
 * with check boxes to select several appointments and act on them at once.
 */
public class AppointmentsScreen extends JPanel {
    private static final Color RED = Theme.ERROR;
    private static final DateTimeFormatter DATE_LONG = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_SHORT = DateTimeFormatter.ofPattern("dd/MM");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static String[] COLUMNS() { return new String[]{I18n.t(""), I18n.t("Étudiant"), I18n.t("Date"), I18n.t("Motif"), I18n.t("Statut"), I18n.t("Action")}; }   // translated each time (language can change)
    private static final int CHECK_COLUMN = 0;
    private static final int ACTION_COLUMN = 5;
    private static final AppointmentStatus[] STATUSES = AppointmentStatus.values();

    private final AppointmentDao dao = new AppointmentDao();
    private final Integer serviceId;
    private final Consumer<Appointment> onOpen;          // opens the detail page
    private List<Appointment> data = new ArrayList<>();
    private List<Appointment> shown = new ArrayList<>();
    private Boolean dateAscending;                       // null = order of the database; set by the Date header
    private final Set<Integer> selectedIds = new HashSet<>();   // ids of the checked appointments
    private AppointmentStatus statusFilter;                     // null = all statuses
    private int hoverRow = -1;                                  // row under the mouse in the check column

    private final JLabel[] statValues = new JLabel[4];
    private final JTextField search = new JTextField();
    private final JButton filterBtn = Buttons.secondary(I18n.t("Filtrer"));
    private final JLabel countLabel = new JLabel(" ");
    private final JLabel message = new JLabel(" ");
    private AppointmentViews views;                   // Liste | Agenda | Kanban | Calendrier
    private final AvailabilityDao availDao = new AvailabilityDao();
    private int slotMinutes = 30;                      // length of one appointment of the service
    private List<model.Availability> slots = new ArrayList<>();
    private final SlotCard slotCard = new SlotCard(); // "Nouveau créneau", opened from a free hour of the agenda

    // bulk bar (shown while at least one row is checked)
    private final JButton bulkConfirm = Buttons.secondary(I18n.t("Confirmer"));
    private final JButton bulkCancel = Buttons.secondary(I18n.t("Annuler"));
    private final JButton bulkClear = Buttons.secondary(I18n.t("Désélectionner"));
    private final SelectionBar selectionBar = new SelectionBar(
            I18n.t("Cochez des rendez-vous pour les confirmer ou les annuler en une fois."), bulkConfirm, bulkCancel, bulkClear);

    private final DefaultTableModel model = new DefaultTableModel(COLUMNS(), 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };

    /** A table that tints the checked rows (without using Swing's own row selection). */
    private final JTable table = new JTable(model) {
        @Override public Component prepareRenderer(TableCellRenderer r, int row, int col) {
            // DefaultTableCellRenderer remembers the last background we set: forget it first.
            if (r instanceof DefaultTableCellRenderer d) d.setBackground(null);
            Component c = super.prepareRenderer(r, row, col);
            if (row < shown.size() && selectedIds.contains(shown.get(row).id())) c.setBackground(Theme.PEACH);
            return c;
        }
    };

    public AppointmentsScreen(Integer serviceId, Consumer<Appointment> onOpen) {
        this.serviceId = serviceId;
        this.onOpen = onOpen;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        add(new PageHeader(Crumbs.t("Mon service / Rendez-vous"), I18n.t("Gestion des rendez-vous"),
                I18n.t("Consultez et traitez les rendez-vous du service.")));
        add(Box.createVerticalStrut(24));
        add(statsRow());
        add(Box.createVerticalStrut(20));
        add(searchCard());
        add(Box.createVerticalStrut(14));
        buildBulkBar();                                   // the selection strip lives inside the table card
        views = new AppointmentViews("manager", tableCard(), onOpen, true,
                AppointmentViews.Kind.LIST, AppointmentViews.Kind.AGENDA, AppointmentViews.Kind.BOARD, AppointmentViews.Kind.MONTH);
        if (serviceId != null) views.onPickHour(slotCard::open);   // a free hour of the agenda: open a slot there
        add(viewBar());
        add(Box.createVerticalStrut(14));
        add(slotCard);
        add(slotCard.gap);
        add(views);                                       // the table, or the week / Kanban / month
        add(Box.createVerticalStrut(6));

        countLabel.setFont(Theme.font(Font.PLAIN, 12));
        countLabel.setForeground(Theme.MUTED);
        countLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(countLabel);
        message.setFont(Theme.font(Font.PLAIN, 13));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(message);

        reload();
    }

    // =====================================================================
    // Layout
    // =====================================================================
    private JPanel statsRow() {
        JPanel row = new JPanel(new GridLayout(1, 4, 20, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setPreferredSize(new Dimension(100, 112));
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 112));
        row.setMinimumSize(new Dimension(0, 112));

        JComponent[] tops = {
            label(I18n.t("Aujourd'hui"), Theme.font(Font.PLAIN, 15), Theme.DARK),
            new StatusChip(I18n.t("À confirmer"), Theme.WARNING_BG, Theme.WARNING),
            label(I18n.t("Confirmés"), Theme.font(Font.PLAIN, 15), Theme.DARK),
            label(I18n.t("Annulés"), Theme.font(Font.PLAIN, 15), Theme.DARK)
        };
        for (int i = 0; i < 4; i++) {
            RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
            card.setLayout(new RtlBoxLayout(card, BoxLayout.Y_AXIS));
            card.setBorder(BorderFactory.createEmptyBorder(16, 22, 14, 22));

            JPanel topHolder = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            topHolder.setOpaque(false);
            topHolder.setAlignmentX(Component.LEFT_ALIGNMENT);
            topHolder.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
            topHolder.add(tops[i]);

            statValues[i] = new JLabel("00");
            statValues[i].setFont(Theme.font(Font.BOLD, 36));
            statValues[i].setForeground(Theme.DARK);
            statValues[i].setAlignmentX(Component.LEFT_ALIGNMENT);

            card.add(topHolder);
            card.add(Box.createVerticalStrut(6));
            card.add(statValues[i]);
            row.add(card);
        }
        return row;
    }

    /** "Affichage" and the view switch, above the list. */
    private JPanel viewBar() {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setOpaque(false);
        bar.setAlignmentX(Component.LEFT_ALIGNMENT);
        JLabel l = new JLabel(I18n.t("Affichage"));
        l.setFont(Theme.font(Font.BOLD, 13));
        l.setForeground(Theme.MUTED);
        bar.add(l, BorderLayout.LINE_START);
        bar.add(views.switcher(), BorderLayout.LINE_END);
        bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        return bar;
    }

    private RoundedPanel searchCard() {
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new BorderLayout(14, 0));
        card.setBorder(BorderFactory.createEmptyBorder(16, 24, 16, 24));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        search.setFont(Theme.BODY);
        search.setBackground(Theme.SURFACE);
        search.setBorder(BorderFactory.createEmptyBorder(0, 2, 0, 2));
        search.putClientProperty("JTextField.placeholderText", I18n.t("Rechercher un étudiant ou une date…"));
        search.setPreferredSize(new Dimension(100, 46));
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e)  { applyFilter(); }
            @Override public void removeUpdate(DocumentEvent e)  { applyFilter(); }
            @Override public void changedUpdate(DocumentEvent e) { applyFilter(); }
        });
        card.add(search, BorderLayout.CENTER);

        filterBtn.setPreferredSize(new Dimension(150, 46));
        filterBtn.addActionListener(e -> showFilterMenu());
        // "Vérifier un justificatif": the code under the seal of a student's PDF receipt (this service only)
        JButton checkReceipt = Buttons.secondary(I18n.t("Vérifier un justificatif"));
        checkReceipt.setPreferredSize(new Dimension(checkReceipt.getPreferredSize().width + 12, 46));
        checkReceipt.addActionListener(e -> ReceiptCheck.show(this, serviceId, true));   // the desk: scan, then "Marquer l'arrivée"
        checkReceipt.setEnabled(serviceId != null);         // no service: nothing to check (never "every service")
        JPanel ends = new JPanel(new java.awt.FlowLayout(java.awt.FlowLayout.TRAILING, 10, 0));
        ends.setOpaque(false);
        ends.add(checkReceipt);
        ends.add(filterBtn);
        card.add(ends, BorderLayout.LINE_END);

        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    /** "Filtrer" opens a small menu to keep one status only. */
    private void showFilterMenu() {
        JPopupMenu menu = new JPopupMenu();
        ButtonGroup group = new ButtonGroup();
        JRadioButtonMenuItem all = new JRadioButtonMenuItem(I18n.t("Tous les statuts"), statusFilter == null);
        all.addActionListener(e -> setStatusFilter(null));
        group.add(all);
        menu.add(all);
        for (AppointmentStatus s : STATUSES) {
            JRadioButtonMenuItem item = new JRadioButtonMenuItem(s.label(), statusFilter == s);
            item.addActionListener(e -> setStatusFilter(s));
            group.add(item);
            menu.add(item);
        }
        menu.show(filterBtn, 0, filterBtn.getHeight() + 4);
    }

    private void setStatusFilter(AppointmentStatus s) {
        statusFilter = s;
        applyFilter();
    }

    // ---------- Bulk bar ----------
    /** Dark bar shown above the table while at least one appointment is checked. */
    private JPanel buildBulkBar() {
        bulkConfirm.addActionListener(e -> bulk(AppointmentStatus.CONFIRMED));
        bulkCancel.addActionListener(e -> bulk(AppointmentStatus.CANCELLED));
        bulkClear.addActionListener(e -> {
            selectedIds.clear();
            updateSelection();
        });
        return selectionBar;
    }

    // ---------- Table ----------
    private RoundedPanel tableCard() {
        TableStyle.apply(table);
        table.setRowSelectionAllowed(false);      // the check boxes are our selection
        table.getColumnModel().getColumn(CHECK_COLUMN).setCellRenderer(new CheckCell());
        table.getColumnModel().getColumn(CHECK_COLUMN).setHeaderRenderer(new CheckHeader());
        table.getColumnModel().getColumn(1).setCellRenderer(new PersonCell());          // photo + name
        table.getColumnModel().getColumn(2).setCellRenderer(new TableStyle.TextCell(false));
        table.getColumnModel().getColumn(3).setCellRenderer(new TableStyle.TextCell(false));
        table.getColumnModel().getColumn(4).setCellRenderer(new TableStyle.StatusCell());
        table.getColumnModel().getColumn(ACTION_COLUMN).setCellRenderer(new DetailsCell());

        int[] widths = {56, 210, 130, 220, 140, 160};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        table.getColumnModel().getColumn(CHECK_COLUMN).setMinWidth(56);
        table.getColumnModel().getColumn(CHECK_COLUMN).setMaxWidth(56);
        table.getColumnModel().getColumn(CHECK_COLUMN).setResizable(false);

        TableStyle.sortable(table, 2, () -> dateAscending, () -> {
            dateAscending = dateAscending == null || !dateAscending;
            applyFilter();
        });
        A11y.tableKeys(table, I18n.t("Liste des rendez-vous"), row -> { if (row < shown.size()) onOpen.accept(shown.get(row)); },
                row -> { if (row < shown.size()) toggleRow(row); });
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                int row = table.rowAtPoint(e.getPoint());
                int col = table.columnAtPoint(e.getPoint());
                if (row < 0 || row >= shown.size()) return;
                if (col == CHECK_COLUMN) toggleRow(row);          // only the check box selects
                else onOpen.accept(shown.get(row));               // anywhere else: the appointment's details
            }
            @Override public void mouseExited(MouseEvent e) { setHover(-1); }
        });
        table.addMouseMotionListener(new MouseMotionAdapter() {
            @Override public void mouseMoved(MouseEvent e) {
                int row = table.rowAtPoint(e.getPoint());
                int col = table.columnAtPoint(e.getPoint());
                boolean clickable = row >= 0;                      // every cell does something: tick or open
                table.setCursor(Cursor.getPredefinedCursor(clickable ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                setHover(col == CHECK_COLUMN ? row : -1);
            }
        });
        // click on the header check box = select / unselect everything shown
        table.getTableHeader().addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (table.getTableHeader().columnAtPoint(e.getPoint()) == CHECK_COLUMN) toggleAll();
            }
        });

        RoundedPanel card = TableStyle.flowCard(table);
        selectionBar.attachTo(card);
        return card;
    }

    private void setHover(int row) {
        if (row == hoverRow) return;
        hoverRow = row;
        table.repaint();
    }

    // =====================================================================
    // Check boxes
    // =====================================================================
    /** Check box drawn in each row of the first column. */
    private class CheckCell implements TableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean foc, int r, int c) {
            boolean on = r < shown.size() && selectedIds.contains(shown.get(r).id());
            JPanel p = new JPanel(new GridBagLayout());
            p.setOpaque(true);
            p.setBackground(t.getBackground());
            p.add(new Tick(on ? Tick.ON : Tick.OFF, r == hoverRow, false));
            return p;
        }
    }

    /** "Select all" check box in the header. */
    private class CheckHeader implements TableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean foc, int r, int c) {
            int state = selectedIds.isEmpty() ? Tick.OFF
                    : (selectedIds.size() >= shown.size() ? Tick.ON : Tick.SOME);
            JPanel p = new JPanel(new GridBagLayout());
            p.setOpaque(true);
            p.setBackground(Theme.SURFACE);                    // same quiet header as the other columns
            p.setBorder(javax.swing.BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));
            p.add(new Tick(state, false, false));
            return p;
        }
    }

    private void toggleRow(int row) {
        int id = shown.get(row).id();
        if (!selectedIds.remove(id)) selectedIds.add(id);
        updateSelection();
    }

    private void toggleAll() {
        if (shown.isEmpty()) return;
        if (selectedIds.size() >= shown.size()) {
            selectedIds.clear();
        } else {
            for (Appointment a : shown) selectedIds.add(a.id());
        }
        updateSelection();
    }

    private List<Appointment> selected() {
        return shown.stream().filter(a -> selectedIds.contains(a.id())).toList();
    }

    /** Refreshes the bulk bar and the table after the selection changed. */
    private void updateSelection() {
        List<Appointment> sel = selected();
        int n = sel.size();
        long confirmable = sel.stream().filter(a -> allowed(a.status(), AppointmentStatus.CONFIRMED)).count();
        long cancellable = sel.stream().filter(a -> allowed(a.status(), AppointmentStatus.CANCELLED)).count();

        selectionBar.update(n, n + (n > 1 ? I18n.t(" rendez-vous sélectionnés") : I18n.t(" rendez-vous sélectionné")));
        bulkConfirm.setText(I18n.t("Confirmer (") + confirmable + ")");
        bulkConfirm.setEnabled(confirmable > 0);
        bulkCancel.setText(I18n.t("Annuler (") + cancellable + ")");
        bulkCancel.setEnabled(cancellable > 0);
        SelectionBar.resize(bulkConfirm);
        SelectionBar.resize(bulkCancel);
        revalidate();
        repaint();
        table.getTableHeader().repaint();
    }

    /** Which status changes are allowed (same rules as in the detail card). */
    private static boolean allowed(AppointmentStatus from, AppointmentStatus to) {
        if (to == AppointmentStatus.CONFIRMED) return from == AppointmentStatus.PENDING;
        if (to == AppointmentStatus.CANCELLED) {
            return from == AppointmentStatus.PENDING || from == AppointmentStatus.CONFIRMED;
        }
        return false;
    }

    private void bulk(AppointmentStatus target) {
        List<Appointment> sel = selected();
        List<Appointment> ok = sel.stream().filter(a -> allowed(a.status(), target)).toList();
        if (ok.isEmpty()) return;
        if (target == AppointmentStatus.CANCELLED) {
            String q = ok.size() > 1 ? I18n.t("Annuler ces ") + ok.size() + I18n.t(" rendez-vous ?") : I18n.t("Annuler ce rendez-vous ?");
            if (JOptionPane.showConfirmDialog(this, q, I18n.t("Confirmation"), JOptionPane.YES_NO_OPTION)
                    != JOptionPane.YES_OPTION) return;
        }
        final int skipped = sel.size() - ok.size();
        bulkConfirm.setEnabled(false);
        bulkCancel.setEnabled(false);
        new SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() throws Exception {
                int done = 0;
                for (Appointment a : ok) {
                    dao.updateStatus(a.id(), target);
                    done++;
                }
                return done;
            }
            @Override protected void done() {
                try {
                    int done = get();
                    selectedIds.clear();
                    reload();
                    String text = done + (done > 1 ? I18n.t(" rendez-vous") : I18n.t(" rendez-vous")) + " : "
                            + target.label().toLowerCase(I18n.locale()) + (done > 1 ? "s." : ".");
                    if (skipped > 0) text += " " + skipped + I18n.t(" ignoré") + (skipped > 1 ? "s" : "") + I18n.t(" (statut incompatible).");
                    setMessage(text, false);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    selectedIds.clear();
                    reload();
                    setMessage(I18n.t("La mise à jour a échoué."), true);
                }
            }
        }.execute();
    }

    // =====================================================================
    // "Voir détails" button
    // =====================================================================
    /** Tinted "Voir détails" button (a quiet action on every row) drawn in the table (the click is handled by the table). */
    private static class DetailsCell implements TableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean foc, int r, int c) {
            JPanel p = new JPanel(new GridBagLayout());
            p.setOpaque(true);
            p.setBackground(t.getBackground());
            GridBagConstraints g = new GridBagConstraints();
            g.anchor = GridBagConstraints.LINE_START;
            g.weightx = 1;
            g.insets = new Insets(0, 8, 0, 0);
            p.add(new PillButton(I18n.t("Voir détails")), g);
            return p;
        }
    }

    private static class PillButton extends JComponent {
        private final String text;

        PillButton(String text) {
            this.text = text;
            setFont(Theme.font(Font.BOLD, 13));
            setPreferredSize(new Dimension(128, 38));
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(Theme.PEACH);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
            g2.setColor(Theme.PRIMARY_TEXT);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(text, (getWidth() - fm.stringWidth(text)) / 2,
                    Theme.baseline(fm, getHeight()));
            g2.dispose();
        }
    }

    // =====================================================================
    // Data
    // =====================================================================
    /** The service's open windows (two months back, six ahead) and its appointment length, for the agenda. */
    private void reloadSlots() {
        if (serviceId == null) return;
        new SwingWorker<Object[], Void>() {
            @Override protected Object[] doInBackground() throws Exception {
                model.Service s = new dao.ServiceDao().findById(serviceId);
                return new Object[]{availDao.findByService(serviceId, LocalDate.now().minusMonths(2), LocalDate.now().plusMonths(6)),
                        s == null ? 30 : s.durationMin()};
            }
            @SuppressWarnings("unchecked")
            @Override protected void done() {
                try {
                    Object[] r = get();
                    slots = (List<model.Availability>) r[0];
                    slotMinutes = Math.max(5, (Integer) r[1]);
                    views.setSlots(slots);
                } catch (Exception ex) {
                    ex.printStackTrace();                       // the agenda still shows the appointments
                }
            }
        }.execute();
    }

    private void reload() {
        reloadSlots();
        new SwingWorker<List<Appointment>, Void>() {
            @Override protected List<Appointment> doInBackground() throws Exception {
                return serviceId == null ? dao.findAll() : dao.findByService(serviceId);
            }
            @Override protected void done() {
                try {
                    data = get();
                    fillNumbers();
                    applyFilter();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("Impossible de charger les rendez-vous."), true);
                }
            }
        }.execute();
    }

    // =====================================================================
    // "Nouveau créneau": a window opened from a free hour of the agenda
    // =====================================================================
    /** A small card above the agenda: the day and start come from the click; the manager picks the end and adds. */
    private final class SlotCard extends RoundedPanel {
        final Component gap = Box.createVerticalStrut(14);
        private final JLabel title = new JLabel();
        private final javax.swing.JComboBox<String> end = new javax.swing.JComboBox<>();
        private final JLabel places = new JLabel(" ");
        private final JLabel error = new JLabel(" ");
        private final JButton add = Buttons.primary(I18n.t("Ajouter le créneau"));
        private LocalDate day;
        private java.time.LocalTime start;

        SlotCard() {
            super(16, Theme.SURFACE, Theme.ACCENT);
            setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
            setBorder(BorderFactory.createEmptyBorder(16, 20, 14, 20));
            setAlignmentX(Component.LEFT_ALIGNMENT);
            title.setFont(Theme.font(Font.BOLD, 16));
            title.setForeground(Theme.DARK);
            title.setAlignmentX(Component.LEFT_ALIGNMENT);
            add(title);
            add(Box.createVerticalStrut(10));

            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            row.setOpaque(false);
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            JLabel until = new JLabel(I18n.t("Jusqu'à"));
            until.setFont(Theme.font(Font.PLAIN, 14));
            until.setForeground(Theme.MUTED);
            end.setFont(Theme.font(Font.PLAIN, 14));
            end.setPreferredSize(new Dimension(110, 38));
            end.getAccessibleContext().setAccessibleName(I18n.t("Heure de fin"));
            end.addActionListener(e -> updatePlaces());
            places.setFont(Theme.font(Font.PLAIN, 13));
            places.setForeground(Theme.MUTED);
            JButton cancel = Buttons.secondary(I18n.t("Annuler"));
            for (JButton b : new JButton[]{add, cancel}) b.setPreferredSize(new Dimension(b.getPreferredSize().width + 8, 38));
            add.addActionListener(e -> save());
            cancel.addActionListener(e -> close());
            row.add(until);
            row.add(Box.createHorizontalStrut(10));
            row.add(end);
            row.add(Box.createHorizontalStrut(14));
            row.add(places);
            row.add(Box.createHorizontalStrut(24));
            row.add(add);
            row.add(Box.createHorizontalStrut(10));
            row.add(cancel);
            add(row);
            add(Box.createVerticalStrut(6));
            error.setFont(Theme.font(Font.PLAIN, 13));
            error.setForeground(RED);
            error.setAlignmentX(Component.LEFT_ALIGNMENT);
            add(error);
            getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(javax.swing.KeyStroke.getKeyStroke("ESCAPE"), "closeSlot");
            getActionMap().put("closeSlot", new javax.swing.AbstractAction() {          // Esc closes the card
                @Override public void actionPerformed(java.awt.event.ActionEvent e) { close(); }
            });
            setVisible(false);
            gap.setVisible(false);
        }

        /** Opens on {@code d} at {@code t}: the end can go up to the next window or 20:00, in whole appointments. */
        void open(LocalDate d, java.time.LocalTime t) {
            day = d;
            start = t;
            String dd = d.format(I18n.date("EEEE d MMMM"));
            title.setText(I18n.f("Nouveau créneau · {0} à {1}", Character.toUpperCase(dd.charAt(0)) + dd.substring(1), t.format(TIME)));
            java.time.LocalTime limit = java.time.LocalTime.of(20, 0);
            for (model.Availability w : slots) {
                if (w.slotDate().equals(d) && w.startTime().isAfter(t) && w.startTime().isBefore(limit)) limit = w.startTime();
            }
            end.removeAllItems();
            int wanted = Math.max(1, (int) Math.ceil(60.0 / slotMinutes));        // about one hour by default
            int pick = 0, n = 0;
            for (java.time.LocalTime e = t.plusMinutes(slotMinutes); !e.isAfter(limit) && e.isAfter(t); e = e.plusMinutes(slotMinutes)) {
                end.addItem(e.format(TIME));
                n++;
                if (n == wanted) pick = n - 1;
            }
            error.setText(" ");
            add.setEnabled(end.getItemCount() > 0);
            if (end.getItemCount() == 0) error.setText(I18n.t("Pas assez de place avant le créneau suivant."));
            else end.setSelectedIndex(Math.min(pick, end.getItemCount() - 1));
            updatePlaces();
            setVisible(true);
            gap.setVisible(true);
            setMaximumSize(new Dimension(Integer.MAX_VALUE, getPreferredSize().height));
            AppointmentsScreen.this.revalidate();
            Feedback.fadeIn(title, Theme.DARK);
            javax.swing.SwingUtilities.invokeLater(() -> {
                scrollRectToVisible(new java.awt.Rectangle(getSize()));
                end.requestFocusInWindow();
            });
        }

        /** One place per appointment that fits: "→ 2 rendez-vous de 30 min". */
        private int capacity() {
            Object v = end.getSelectedItem();
            if (v == null || start == null) return 0;
            long minutes = java.time.Duration.between(start, java.time.LocalTime.parse((String) v)).toMinutes();
            return (int) (minutes / slotMinutes);
        }

        private void updatePlaces() {
            int c = capacity();
            places.setText(c <= 0 ? " " : I18n.f("→ {0} rendez-vous de {1} min", c, slotMinutes));
        }

        void close() {
            if (!isVisible()) return;
            setVisible(false);
            gap.setVisible(false);
            AppointmentsScreen.this.revalidate();
            AppointmentsScreen.this.repaint();
        }

        private void save() {
            Object v = end.getSelectedItem();
            if (v == null) return;
            final LocalDate d = day;
            final java.time.LocalTime s = start, e = java.time.LocalTime.parse((String) v);
            final int cap = capacity();
            if (java.time.LocalDateTime.of(d, s).isBefore(java.time.LocalDateTime.now())) {
                Feedback.error(error, I18n.t("Ce moment est déjà passé."), this);
                return;
            }
            Feedback.busy(add, true, null);
            error.setText(" ");
            new SwingWorker<Boolean, Void>() {
                @Override protected Boolean doInBackground() throws Exception {
                    if (availDao.overlaps(serviceId, d, s, e)) return false;
                    availDao.add(serviceId, d, s, e, cap);
                    return true;
                }
                @Override protected void done() {
                    Feedback.busy(add, false, null);
                    try {
                        if (get()) {
                            close();
                            reloadSlots();
                            setMessage(I18n.f("Créneau ouvert le {0}, {1} – {2}. Les étudiants peuvent le réserver.",
                                    d.format(DATE_LONG), s.format(TIME), e.format(TIME)), false);
                        } else {
                            Feedback.error(error, I18n.t("Un créneau existe déjà sur cette plage horaire."), SlotCard.this);
                        }
                    } catch (Exception ex) {
                        if (ex.getCause() instanceof BookingRuleException rule) {
                            Feedback.error(error, rule.getMessage(), SlotCard.this);
                            return;
                        }
                        ex.printStackTrace();
                        Feedback.error(error, I18n.t("L'ajout a échoué. Vérifiez la connexion à la base de données."), SlotCard.this);
                    }
                }
            }.execute();
        }
    }

    private void fillNumbers() {
        LocalDate today = LocalDate.now();
        statValues[0].setText(String.format("%02d", data.stream().filter(a -> a.date().equals(today)).count()));
        statValues[1].setText(String.format("%02d", count(AppointmentStatus.PENDING)));
        statValues[2].setText(String.format("%02d", count(AppointmentStatus.CONFIRMED)));
        statValues[3].setText(String.format("%02d", count(AppointmentStatus.CANCELLED)));
    }

    private long count(AppointmentStatus s) {
        return data.stream().filter(a -> a.status() == s).count();
    }

    private void applyFilter() {
        String q = search.getText().trim().toLowerCase(I18n.locale());
        shown = data.stream()
                .filter(a -> q.isEmpty() || (a.studentName() + " " + a.reason() + " " + a.reference() + " "
                        + a.date().format(DATE_LONG) + " " + a.date().format(DATE_SHORT) + " "
                        + a.startTime().format(TIME)).toLowerCase(I18n.locale()).contains(q))
                .filter(a -> statusFilter == null || a.status() == statusFilter)
                .toList();
        if (dateAscending != null) {                     // the Date header: oldest or newest first
            java.util.Comparator<Appointment> byDate = java.util.Comparator.comparing(Appointment::date).thenComparing(Appointment::startTime);
            shown = new ArrayList<>(shown);
            shown.sort(dateAscending ? byDate : byDate.reversed());
        }

        // a row that is no longer shown can no longer be checked
        Set<Integer> visible = new HashSet<>();
        for (Appointment a : shown) visible.add(a.id());
        selectedIds.retainAll(visible);

        model.setRowCount(0);
        for (Appointment a : shown) {
            model.addRow(new Object[]{"", new PersonCell.Person(a.studentId(), a.studentName()),
                    a.date().format(DATE_SHORT) + " " + a.startTime().format(TIME),
                    a.reason(), a.status(), I18n.t("Voir détails")});
        }
        PersonCell.loadPhotos(table, 1);
        views.setAppointments(shown);
        countLabel.setText(shown.size() + I18n.t(" rendez-vous")
                + (statusFilter == null ? "" : I18n.t(" · statut : ") + statusFilter.label().toLowerCase(I18n.locale())));
        updateSelection();
    }

    // =====================================================================
    // Helpers
    // =====================================================================
    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private void setMessage(String text, boolean error) {
        message.setText(text);
        message.setForeground(error ? RED : Theme.SUCCESS);
    }
}