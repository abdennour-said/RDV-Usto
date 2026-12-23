package ui.admin;

import ui.common.ReceiptCheck;
import ui.common.A11y;
import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.AppointmentDao;
import model.Appointment;
import model.AppointmentStatus;
import ui.common.FitPanel;
import ui.common.Buttons;
import ui.common.RoundedPanel;
import ui.common.StatusChip;
import ui.common.TableStyle;
import ui.common.PersonCell;
import ui.common.ServiceCell;
import ui.common.Theme;
import ui.common.AppointmentViews;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Administrator screen "Gestion des rendez-vous" (Figma 40:196): every appointment of every service. */
public class AdminAppointmentsScreen extends JPanel {
    private static final Color RED = Theme.ERROR;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static String[] COLUMNS() { return new String[]{I18n.t("Étudiant"), I18n.t("Service"), I18n.t("Date"), I18n.t("Statut"), I18n.t("Action")}; }   // translated each time (language can change)
    private static final int ACTION_COLUMN = 4;
    private static final AppointmentStatus[] STATUSES = AppointmentStatus.values();

    private final AppointmentDao dao = new AppointmentDao();

    private List<Appointment> all = new ArrayList<>();
    private List<Appointment> shown = new ArrayList<>();
    private List<String> serviceNames = new ArrayList<>();
    private boolean loading;

    private final JTextField search = new JTextField();
    private final JComboBox<String> serviceFilter = new JComboBox<>(new String[]{I18n.t("Tous les services")});
    private final JComboBox<String> statusFilter = new JComboBox<>(statusItems());

    private final RoundedPanel detail = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER) {
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }
        @Override public Dimension getMinimumSize() { return new Dimension(0, getPreferredSize().height); }
    };
    private final JLabel detailTitle = new JLabel(I18n.t("Détails du rendez-vous"));
    private final JLabel refValue = value();
    private final JLabel studentValue = value();
    private final JLabel serviceValue = value();
    private final JLabel dateValue = value();
    private final JLabel timeValue = value();
    private final JLabel durationValue = value();
    private final JPanel statusHolder = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
    private final JTextArea reasonValue = new JTextArea();

    private final DefaultTableModel model = new DefaultTableModel(COLUMNS(), 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable table = new JTable(model);
    private AppointmentViews views;                   // Liste | Calendrier
    private final JLabel countLabel = new JLabel(" ");
    private final JLabel message = new JLabel(" ");

    public AdminAppointmentsScreen() {
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        add(label(I18n.t("Gestion des rendez-vous"), Theme.font(Font.BOLD, 32), Theme.DARK));   // large title, as on every page (no breadcrumb)
        add(Box.createVerticalStrut(14));
        add(label(I18n.t("Suivi des demandes de rendez-vous de tous les services."), Theme.font(Font.PLAIN, 15), Theme.MUTED));
        add(Box.createVerticalStrut(20));
        add(buildFilterCard());
        add(Box.createVerticalStrut(16));
        add(buildDetail());
        views = new AppointmentViews("admin", tableCard(), this::openDetail, true,
                AppointmentViews.Kind.LIST, AppointmentViews.Kind.MONTH);
        add(viewBar());
        add(Box.createVerticalStrut(14));
        add(views);                                       // the table, or the month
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

    private static String[] statusItems() {
        String[] items = new String[STATUSES.length + 1];
        items[0] = I18n.t("Tous les statuts");
        for (int i = 0; i < STATUSES.length; i++) items[i + 1] = STATUSES[i].label();
        return items;
    }

    // =====================================================================
    // Layout
    // =====================================================================
    private RoundedPanel buildFilterCard() {
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new BorderLayout(14, 0));
        card.setBorder(BorderFactory.createEmptyBorder(14, 20, 14, 20));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        search.setFont(Theme.BODY);
        search.putClientProperty("JTextField.placeholderText", I18n.t("Recherche par étudiant, service ou date"));
        search.putClientProperty("JTextField.padding", new Insets(0, 14, 0, 14));
        search.setPreferredSize(new Dimension(100, 42));
        card.add(search, BorderLayout.CENTER);

        serviceFilter.setFont(Theme.BODY);
        statusFilter.setFont(Theme.BODY);
        serviceFilter.setPreferredSize(new Dimension(210, 42));
        statusFilter.setPreferredSize(new Dimension(160, 42));
        JButton reset = Buttons.secondary(I18n.t("Réinitialiser"));
        reset.setPreferredSize(new Dimension(reset.getPreferredSize().width, 42));
        reset.addActionListener(e -> {
            search.setText("");
            serviceFilter.setSelectedIndex(0);
            statusFilter.setSelectedIndex(0);
        });
        JButton checkReceipt = Buttons.secondary(I18n.t("Vérifier un justificatif"));   // every service
        checkReceipt.setPreferredSize(new Dimension(checkReceipt.getPreferredSize().width + 8, 42));
        checkReceipt.addActionListener(e -> ReceiptCheck.show(this, null));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 10, 0));
        right.setOpaque(false);
        right.add(checkReceipt);
        right.add(serviceFilter);
        right.add(statusFilter);
        right.add(reset);
        card.add(right, BorderLayout.LINE_END);

        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e)  { applyFilter(); }
            @Override public void removeUpdate(DocumentEvent e)  { applyFilter(); }
            @Override public void changedUpdate(DocumentEvent e) { applyFilter(); }
        });
        serviceFilter.addActionListener(e -> { if (!loading) applyFilter(); });
        statusFilter.addActionListener(e -> applyFilter());

        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    private RoundedPanel buildDetail() {
        detail.setLayout(new RtlBoxLayout(detail, BoxLayout.Y_AXIS));
        detail.setBorder(BorderFactory.createEmptyBorder(20, 24, 18, 24));
        detail.setAlignmentX(Component.LEFT_ALIGNMENT);

        detailTitle.setFont(Theme.font(Font.BOLD, 18));
        detailTitle.setForeground(Theme.DARK);
        detailTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        detail.add(detailTitle);
        detail.add(Box.createVerticalStrut(14));

        statusHolder.setOpaque(false);

        JPanel row1 = new FitPanel(new GridLayout(1, 4, 16, 0));
        row1.setAlignmentX(Component.LEFT_ALIGNMENT);
        row1.add(info(I18n.t("Référence"), refValue));
        row1.add(info(I18n.t("Étudiant"), studentValue));
        row1.add(info(I18n.t("Service"), serviceValue));
        row1.add(info(I18n.t("Statut"), statusHolder));
        detail.add(row1);
        detail.add(Box.createVerticalStrut(12));

        JPanel row2 = new FitPanel(new GridLayout(1, 4, 16, 0));
        row2.setAlignmentX(Component.LEFT_ALIGNMENT);
        row2.add(info(I18n.t("Date"), dateValue));
        row2.add(info(I18n.t("Heure"), timeValue));
        row2.add(info(I18n.t("Durée"), durationValue));
        row2.add(info("", new JLabel(" ")));
        detail.add(row2);
        detail.add(Box.createVerticalStrut(12));

        reasonValue.setEditable(false);

        ((javax.swing.text.DefaultCaret) reasonValue.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);   // read-only: setting the text must not scroll the page
        reasonValue.setLineWrap(true);
        reasonValue.setWrapStyleWord(true);
        reasonValue.setOpaque(false);
        reasonValue.setFont(Theme.BODY);
        reasonValue.setForeground(Theme.DARK);
        reasonValue.setBorder(null);
        JPanel reasonBox = info(I18n.t("Motif"), reasonValue);
        reasonBox.setAlignmentX(Component.LEFT_ALIGNMENT);
        detail.add(reasonBox);
        detail.add(Box.createVerticalStrut(12));

        JButton close = Buttons.secondary(I18n.t("Fermer"));
        close.setPreferredSize(new Dimension(close.getPreferredSize().width, 42));
        close.addActionListener(e -> closeDetail());
        JPanel buttons = new FitPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        buttons.add(close);
        detail.add(buttons);

        detail.setVisible(false);
        return detail;
    }

    private static JPanel info(String title, JComponent content) {
        JPanel p = new FitPanel(null);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        p.add(label(title, Theme.font(Font.BOLD, 13), Theme.MUTED));
        p.add(Box.createVerticalStrut(4));
        content.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(content);
        return p;
    }

    private static JLabel value() {
        JLabel l = new JLabel(" ");
        l.setFont(Theme.BODY);
        l.setForeground(Theme.DARK);
        return l;
    }

    /** "Affichage" and the view switch, above the list. */
    private JPanel viewBar() {
        JPanel bar = new JPanel(new java.awt.BorderLayout());
        bar.setOpaque(false);
        bar.setAlignmentX(Component.LEFT_ALIGNMENT);
        bar.add(label(I18n.t("Affichage"), Theme.font(Font.BOLD, 13), Theme.MUTED), java.awt.BorderLayout.LINE_START);
        bar.add(views.switcher(), java.awt.BorderLayout.LINE_END);
        bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
        return bar;
    }

    private RoundedPanel tableCard() {
        TableStyle.apply(table);
        table.getColumnModel().getColumn(0).setCellRenderer(new PersonCell());          // photo + name
        table.getColumnModel().getColumn(1).setCellRenderer(new ServiceCell(false));    // icon + service
        table.getColumnModel().getColumn(2).setCellRenderer(new TableStyle.TextCell(false));
        table.getColumnModel().getColumn(3).setCellRenderer(new TableStyle.StatusCell());
        table.getColumnModel().getColumn(ACTION_COLUMN).setCellRenderer(new DetailsCell());
        int[] widths = {240, 240, 140, 140, 140};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);

        A11y.tableKeys(table, I18n.t("Liste des rendez-vous"), row -> { if (row < shown.size()) openDetail(shown.get(row)); }, null);
        serviceFilter.getAccessibleContext().setAccessibleName(I18n.t("Filtrer par service"));
        statusFilter.getAccessibleContext().setAccessibleName(I18n.t("Filtrer par statut"));
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                int row = table.rowAtPoint(e.getPoint());
                int col = table.columnAtPoint(e.getPoint());
                if (row >= 0 && row < shown.size() && col == ACTION_COLUMN) openDetail(shown.get(row));
            }
        });
        table.addMouseMotionListener(new MouseMotionAdapter() {
            @Override public void mouseMoved(MouseEvent e) {
                boolean onAction = table.columnAtPoint(e.getPoint()) == ACTION_COLUMN
                        && table.rowAtPoint(e.getPoint()) >= 0;
                table.setCursor(Cursor.getPredefinedCursor(onAction ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
            }
        });

        RoundedPanel card = TableStyle.card(table);
        card.setPreferredSize(new Dimension(100, 460));
        return card;
    }

    /** Outlined "Détails" button look (the click is handled by the table). */
    private static class DetailsCell implements TableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean foc, int r, int c) {
            JLabel b = new JLabel(I18n.t("Détails"), SwingConstants.CENTER);
            b.setFont(Theme.font(Font.BOLD, 13));
            b.setForeground(Theme.PRIMARY_TEXT);
            b.setOpaque(true);
            b.setBackground(Theme.SURFACE);
            b.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(Theme.BORDER, 1, true),
                    BorderFactory.createEmptyBorder(8, 18, 8, 18)));
            JPanel p = new JPanel(new GridBagLayout());
            p.setOpaque(true);
            p.setBackground(sel ? t.getSelectionBackground() : t.getBackground());
            GridBagConstraints g = new GridBagConstraints();
            g.anchor = GridBagConstraints.LINE_START;
            g.weightx = 1;
            g.insets = new Insets(0, 8, 0, 0);
            p.add(b, g);
            return p;
        }
    }

    // =====================================================================
    // Data
    // =====================================================================
    private void reload() {
        new SwingWorker<List<Appointment>, Void>() {
            @Override protected List<Appointment> doInBackground() throws Exception {
                List<Appointment> list = new ArrayList<>(dao.findAll());
                list.sort(Comparator.comparing(Appointment::date).thenComparing(Appointment::startTime).reversed());
                return list;
            }
            @Override protected void done() {
                try {
                    all = get();
                    fillServiceFilter();
                    applyFilter();
                } catch (Exception ex) {
                    loading = false;
                    ex.printStackTrace();
                    setMessage(I18n.t("Impossible de charger les rendez-vous."));
                }
            }
        }.execute();
    }

    private void fillServiceFilter() {
        String keep = serviceFilter.getSelectedIndex() > 0 ? (String) serviceFilter.getSelectedItem() : null;
        serviceNames = all.stream().map(Appointment::serviceName).distinct().sorted().toList();
        loading = true;
        serviceFilter.removeAllItems();
        serviceFilter.addItem(I18n.t("Tous les services"));
        for (String n : serviceNames) serviceFilter.addItem(n);
        if (keep != null && serviceNames.contains(keep)) serviceFilter.setSelectedItem(keep);
        else serviceFilter.setSelectedIndex(0);
        loading = false;
    }

    private void applyFilter() {
        String q = search.getText().trim().toLowerCase(I18n.locale());
        int si = serviceFilter.getSelectedIndex();
        String service = si > 0 ? serviceNames.get(si - 1) : null;
        int st = statusFilter.getSelectedIndex();
        AppointmentStatus status = st > 0 ? STATUSES[st - 1] : null;

        shown = all.stream()
                .filter(a -> q.isEmpty() || (a.studentName() + " " + a.serviceName() + " "
                        + a.date().format(DATE) + " " + a.reference()).toLowerCase(I18n.locale()).contains(q))
                .filter(a -> service == null || a.serviceName().equals(service))
                .filter(a -> status == null || a.status() == status)
                .toList();

        model.setRowCount(0);
        for (Appointment a : shown) {
            model.addRow(new Object[]{new PersonCell.Person(a.studentId(), a.studentName()), a.serviceName(), a.date().format(DATE), a.status(), I18n.t("Détails")});
        }
        PersonCell.loadPhotos(table, 0);
        views.setAppointments(shown);
        countLabel.setText(shown.size() + (shown.size() > 1 ? I18n.t(" rendez-vous") : I18n.t(" rendez-vous"))
                + (shown.size() == all.size() ? "" : I18n.t(" sur ") + all.size()));
    }

    // =====================================================================
    // Detail card
    // =====================================================================
    private void openDetail(Appointment a) {
        detailTitle.setText(I18n.t("Détails du rendez-vous ") + a.reference());
        refValue.setText(a.reference());
        studentValue.setText(a.studentName());
        serviceValue.setText(I18n.data(a.serviceName()));
        dateValue.setText(a.date().format(DATE));
        timeValue.setText(a.startTime().format(TIME) + " – " + a.startTime().plusMinutes(a.durationMin()).format(TIME));
        durationValue.setText(a.durationMin() + I18n.t(" min"));
        reasonValue.setText(a.reason() == null || a.reason().isBlank() ? "—" : a.reason());
        statusHolder.removeAll();
        statusHolder.add(new StatusChip(a.status()));
        detail.setVisible(true);
        revalidate();
        repaint();
        SwingUtilities.invokeLater(() ->
                detail.scrollRectToVisible(new Rectangle(0, 0, detail.getWidth(), detail.getHeight())));
    }

    private void closeDetail() {
        detail.setVisible(false);
        revalidate();
        repaint();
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

    private void setMessage(String text) {
        message.setText(text);
        message.setForeground(RED);
    }
}