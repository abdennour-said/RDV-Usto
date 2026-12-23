package ui.manager;

import ui.common.DashTile;
import ui.common.ApptParts;
import javax.swing.JComponent;
import ui.common.A11y;
import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.RequestDao;
import model.Request;
import model.RequestStatus;
import ui.common.PageHeader;
import ui.common.RequestStatusCell;
import ui.common.RoundedPanel;
import ui.common.SelectionBar;
import ui.common.TableStyle;
import ui.common.Tick;
import ui.common.Buttons;
import ui.common.PersonCell;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.RowFilter;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableRowSorter;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.awt.Insets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Manager screen: read the requests sent by students and accept, refuse or put them in review. */
public class RequestsScreen extends JPanel {
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter SHORT = DateTimeFormatter.ofPattern("dd/MM HH:mm");   // the list: day and time
    private static String[] COLUMNS() { return new String[]{I18n.t(""), I18n.t("Reçue le"), I18n.t("Étudiant et objet"), I18n.t("Objet"), I18n.t("Statut")}; }   // translated each time (language can change)
    private static final int CHECK_COLUMN = 0;
    private static final Color CHECKED_TINT = Theme.PEACH;

    private final RequestDao dao = new RequestDao();
    private final Integer serviceId;
    private final Consumer<Request> onOpen;               // opens the treatment page
    private List<Request> data = new ArrayList<>();
    private Boolean dateAscending;                       // null = order of the database; set by the "Reçue le" header
    private final Set<Integer> checkedIds = new HashSet<>();    // ids of the requests with a ticked box
    private int hoverRow = -1;                                  // view row under the mouse in the check column

    // bulk bar (shown while at least one box is ticked)
    private final JButton bulkRefuse = Buttons.secondary(I18n.t("Refuser"));
    private final JButton bulkReview = Buttons.secondary(I18n.t("Mettre en examen"));
    private final JButton bulkAccept = Buttons.secondary(I18n.t("Accepter"));
    private final JButton bulkClear = Buttons.secondary("×");   // short: the strip stays on one line
    {
        bulkClear.setToolTipText(I18n.t("Désélectionner"));
        bulkClear.getAccessibleContext().setAccessibleName(I18n.t("Désélectionner"));
        bulkClear.setFont(Theme.font(Font.BOLD, 18));
        bulkReview.setToolTipText(I18n.t("Mettre en examen"));
    }
    private final SelectionBar selectionBar = new SelectionBar(
            I18n.t("Cochez des demandes pour les traiter en une fois."), bulkRefuse, bulkReview, bulkAccept, bulkClear);

    private final DefaultTableModel model = new DefaultTableModel(COLUMNS(), 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable table = new JTable(model) {
        @Override public Component prepareRenderer(TableCellRenderer r, int row, int col) {
            // DefaultTableCellRenderer remembers the last background we set: forget it first.
            if (r instanceof DefaultTableCellRenderer d) d.setBackground(null);
            Component c = super.prepareRenderer(r, row, col);
            if (isChecked(row)) c.setBackground(CHECKED_TINT);
            return c;
        }
        @Override public void changeSelection(int row, int col, boolean toggle, boolean extend) {
            if (col == CHECK_COLUMN) return;      // a click on a check box must not open the detail
            super.changeSelection(row, col, toggle, extend);
        }
    };
    private final TableRowSorter<DefaultTableModel> sorter = new TableRowSorter<>(model);
    private final JTextField search = new JTextField();
    private final DashTile[] tiles = new DashTile[4];
    private RequestStatus statusFilter;                  // a tile clicked: only that status (null = all)
    private final JLabel listTitle = new JLabel(" ");
    private final JPanel detailBody = new JPanel(new java.awt.CardLayout());
    private final JPanel detailPill = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
    private final JLabel detailWho = new JLabel(" ");
    private final ui.common.WrapText titleText = new ui.common.WrapText("", Theme.font(Font.BOLD, 18), Theme.DARK, 280);     // the subject, wrapped on several lines
    private final JButton actAccept = button(I18n.t("Accepter"), true);
    private final JButton actReview = button(I18n.t("Mettre en examen"), false);
    private final JButton actRefuse = button(I18n.t("Refuser"), false);
    private final JButton actOpen = button(I18n.t("Ouvrir la demande"), false);
    private final JLabel message = new JLabel(" ");

    private final JLabel detailTitle = new JLabel(I18n.t("Sélectionnez une demande"));
    private final JLabel detailMeta = new JLabel(" ");
    private final JTextArea detailText = new JTextArea();
    private final JLabel replyLabel = new JLabel(I18n.t("Votre réponse à l'étudiant"));
    private final JTextArea replyArea = new JTextArea();

    public RequestsScreen(Integer serviceId, Consumer<Request> onOpen) {
        this.serviceId = serviceId;
        this.onOpen = onOpen;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        add(new PageHeader(Crumbs.t("Mon service / Demandes étudiants"), I18n.t("Demandes des étudiants"),
                I18n.t("Lisez les demandes reçues et donnez-y suite.")));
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

        add(statsRow());
        add(Box.createVerticalStrut(20));
        add(toolbar());
        add(Box.createVerticalStrut(10));
        message.setFont(Theme.font(Font.PLAIN, 13));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(message);
        add(Box.createVerticalStrut(6));
        buildBulkBar();                                   // the selection strip lives inside the table card

        // an inbox: the list, and the selected request beside it
        JPanel body = new JPanel(new BorderLayout(16, 0));
        body.setOpaque(false);
        body.setAlignmentX(Component.LEFT_ALIGNMENT);
        body.add(tableCard(), BorderLayout.CENTER);
        JComponent detail = detailCard();
        detail.setPreferredSize(new Dimension(320, 520));
        body.add(detail, BorderLayout.LINE_END);
        body.addComponentListener(new java.awt.event.ComponentAdapter() {   // small window: a narrower detail, the list keeps its room
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                int w = Math.max(270, Math.min(340, (int) (body.getWidth() * 0.34)));
                if (detail.getPreferredSize().width != w) {
                    detail.setPreferredSize(new Dimension(w, 520));
                    body.revalidate();
                }
            }
        });
        body.setPreferredSize(new Dimension(100, 520));
        body.setMaximumSize(new Dimension(Integer.MAX_VALUE, 520));
        add(body);

        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) showDetail();
        });
        reload(null);
    }

    // ---------- Number tiles (they are also the status filter) ----------
    private JPanel statsRow() {
        JPanel row = new JPanel(new GridLayout(1, 4, 16, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        RequestStatus[] st = {RequestStatus.NEW, RequestStatus.IN_REVIEW, RequestStatus.ACCEPTED, RequestStatus.REJECTED};
        String[] names = {I18n.t("Nouvelles"), I18n.t("En cours d'examen"), I18n.t("Acceptées"), I18n.t("Refusées")};
        int[] glyphs = {ApptParts.Glyph.DOC, ApptParts.Glyph.CLOCK, ApptParts.Glyph.CHECK, ApptParts.Glyph.TAG};
        Color[] colors = {Theme.PRIMARY, Theme.WARNING, Theme.SUCCESS, Theme.ERROR};
        for (int i = 0; i < 4; i++) {
            RequestStatus s = st[i];
            tiles[i] = new DashTile(glyphs[i], colors[i], names[i], () -> setStatusFilter(statusFilter == s ? null : s));
            row.add(tiles[i]);
        }
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private void setStatusFilter(RequestStatus s) {
        statusFilter = s;
        RequestStatus[] st = {RequestStatus.NEW, RequestStatus.IN_REVIEW, RequestStatus.ACCEPTED, RequestStatus.REJECTED};
        for (int i = 0; i < 4; i++) tiles[i].setSelected(st[i] == s);
        applyFilter();
    }

    // ---------- Search ----------
    private JPanel toolbar() {
        JPanel bar = new JPanel(new BorderLayout(16, 0));
        bar.setOpaque(false);
        bar.setAlignmentX(Component.LEFT_ALIGNMENT);
        bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));

        search.putClientProperty("JTextField.placeholderText", I18n.t("Rechercher un étudiant ou un objet…"));
        search.putClientProperty("JTextField.padding", new Insets(0, 14, 0, 14));
        search.putClientProperty("JTextField.showClearButton", true);
        search.setFont(Theme.BODY);
        search.setBackground(Theme.SURFACE);
        search.setPreferredSize(new Dimension(360, 40));
        search.getAccessibleContext().setAccessibleName(I18n.t("Rechercher un étudiant ou un objet…"));
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e)  { applyFilter(); }
            @Override public void removeUpdate(DocumentEvent e)  { applyFilter(); }
            @Override public void changedUpdate(DocumentEvent e) { applyFilter(); }
        });
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        left.setOpaque(false);
        left.add(search);
        bar.add(left, BorderLayout.LINE_START);
        listTitle.setFont(Theme.font(Font.PLAIN, 13));
        listTitle.setForeground(Theme.MUTED);
        bar.add(listTitle, BorderLayout.LINE_END);
        return bar;
    }

    private static JButton button(String text, boolean primary) {
        JButton b = primary ? Buttons.primary(text) : Buttons.secondary(text);   // the app's shared styles
        b.setPreferredSize(new Dimension(b.getPreferredSize().width, 42));
        return b;
    }

    // ---------- Table ----------
    private RoundedPanel tableCard() {
        TableStyle.apply(table);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setRowSorter(sorter);
        for (int i = 0; i < COLUMNS().length; i++) sorter.setSortable(i, false);
        TableStyle.sortable(table, 1, () -> dateAscending, () -> {
            dateAscending = dateAscending == null || !dateAscending;
            fillTable();
        });

        table.getColumnModel().getColumn(CHECK_COLUMN).setCellRenderer(new CheckCell());
        table.getColumnModel().getColumn(CHECK_COLUMN).setHeaderRenderer(new CheckHeader());
        table.getColumnModel().getColumn(1).setCellRenderer(new DayCell());
        table.getColumnModel().getColumn(2).setCellRenderer(new PersonCell());          // photo + name
        table.getColumnModel().getColumn(3).setCellRenderer(new TableStyle.TextCell(false));
        table.getColumnModel().getColumn(4).setCellRenderer(new RequestStatusCell());
        // the subject is the grey second line of the student cell: the "Objet" column is only kept in
        // the model (for the search), so names and subjects are no longer cut in half
        table.removeColumn(table.getColumnModel().getColumn(3));
        int[] widths = {48, 84, 320, 170};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        table.getColumnModel().getColumn(CHECK_COLUMN).setMinWidth(48);
        table.getColumnModel().getColumn(CHECK_COLUMN).setMaxWidth(48);
        table.getColumnModel().getColumn(1).setMinWidth(88);
        table.getColumnModel().getColumn(2).setMinWidth(170);
        table.getColumnModel().getColumn(3).setMinWidth(158);
        table.getColumnModel().getColumn(CHECK_COLUMN).setResizable(false);

        A11y.tableKeys(table, I18n.t("Liste des demandes"), row -> openSelected(), this::toggleRow);
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                int row = table.rowAtPoint(e.getPoint());
                if (row < 0) return;
                if (table.columnAtPoint(e.getPoint()) == CHECK_COLUMN) toggleRow(row);
                else if (e.getClickCount() == 2) openSelected();          // double-click opens the request
            }
            @Override public void mouseExited(MouseEvent e) { setHover(-1); }
        });
        table.addMouseMotionListener(new MouseMotionAdapter() {
            @Override public void mouseMoved(MouseEvent e) {
                int row = table.rowAtPoint(e.getPoint());
                boolean onBox = row >= 0 && table.columnAtPoint(e.getPoint()) == CHECK_COLUMN;
                table.setCursor(Cursor.getPredefinedCursor(onBox ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR));
                setHover(onBox ? row : -1);
            }
        });
        table.getTableHeader().addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (table.getTableHeader().columnAtPoint(e.getPoint()) == CHECK_COLUMN) toggleAll();
            }
        });

        RoundedPanel card = TableStyle.card(table);
        selectionBar.attachTo(card);
        card.setPreferredSize(new Dimension(100, 520));
        return card;
    }

    private void setHover(int row) {
        if (row == hoverRow) return;
        hoverRow = row;
        table.repaint();
    }

    /** "11/12" with the time under it in grey: two short lines instead of one cut one. */
    private static final class DayCell implements TableCellRenderer {
        private static final java.time.format.DateTimeFormatter DAY = I18n.date("dd/MM"), TIME = I18n.date("HH:mm");
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) {
            JPanel p = new JPanel();
            p.setOpaque(true);
            p.setBackground(t.getBackground());
            p.setLayout(new ui.common.RtlBoxLayout(p, javax.swing.BoxLayout.Y_AXIS));
            p.setBorder(BorderFactory.createEmptyBorder(0, 16, 0, 6));
            java.time.LocalDateTime when = v instanceof java.time.LocalDateTime d ? d : null;
            JLabel day = new JLabel(when == null ? "" : when.format(DAY));
            day.setFont(Theme.font(Font.BOLD, 14));
            day.setForeground(Theme.DARK);
            JLabel time = new JLabel(when == null ? "" : when.format(TIME));
            time.setFont(Theme.font(Font.PLAIN, 12));
            time.setForeground(Theme.MUTED);
            p.add(Box.createVerticalGlue());
            p.add(day);
            p.add(time);
            p.add(Box.createVerticalGlue());
            p.getAccessibleContext().setAccessibleName(when == null ? "" : when.format(SHORT));
            return p;
        }
    }

    // ---------- Check boxes ----------
    private boolean isChecked(int viewRow) {
        if (viewRow < 0 || viewRow >= table.getRowCount()) return false;
        int m = table.convertRowIndexToModel(viewRow);
        return m >= 0 && m < data.size() && checkedIds.contains(data.get(m).id());
    }

    private class CheckCell implements TableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean foc, int r, int c) {
            JPanel p = new JPanel(new GridBagLayout());
            p.setOpaque(true);
            p.setBackground(sel ? t.getSelectionBackground() : t.getBackground());
            p.add(new Tick(isChecked(r) ? Tick.ON : Tick.OFF, r == hoverRow, false));
            return p;
        }
    }

    /** "Select all" box in the header: ticks every request currently listed. */
    private class CheckHeader implements TableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean foc, int r, int c) {
            int shown = table.getRowCount(), ticked = 0;
            for (int i = 0; i < shown; i++) if (isChecked(i)) ticked++;
            int state = ticked == 0 ? Tick.OFF : (ticked == shown ? Tick.ON : Tick.SOME);
            JPanel p = new JPanel(new GridBagLayout());
            p.setOpaque(true);
            p.setBackground(Theme.SURFACE);                    // same quiet header as the other columns
            p.setBorder(javax.swing.BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));
            p.add(new Tick(state, false, false));
            return p;
        }
    }

    private void toggleRow(int viewRow) {
        int id = data.get(table.convertRowIndexToModel(viewRow)).id();
        if (!checkedIds.remove(id)) checkedIds.add(id);
        updateChecked();
    }

    private void toggleAll() {
        int shown = table.getRowCount();
        if (shown == 0) return;
        boolean allTicked = true;
        for (int i = 0; i < shown; i++) if (!isChecked(i)) allTicked = false;
        for (int i = 0; i < shown; i++) {
            int id = data.get(table.convertRowIndexToModel(i)).id();
            if (allTicked) checkedIds.remove(id); else checkedIds.add(id);
        }
        updateChecked();
    }

    /** The ticked requests that are still listed (a filtered-out request is never processed). */
    private List<Request> checked() {
        List<Request> list = new ArrayList<>();
        for (int i = 0; i < table.getRowCount(); i++) {
            if (isChecked(i)) list.add(data.get(table.convertRowIndexToModel(i)));
        }
        return list;
    }

    private void updateChecked() {
        List<Request> sel = checked();
        int n = sel.size();
        long toReview = sel.stream().filter(r -> allowed(r.status(), RequestStatus.IN_REVIEW)).count();
        long toAnswer = sel.stream().filter(r -> allowed(r.status(), RequestStatus.ACCEPTED)).count();

        selectionBar.update(n, n + (n > 1 ? I18n.t(" demandes sélectionnées") : I18n.t(" demande sélectionnée")));
        bulkReview.setText(I18n.t("Examiner (") + toReview + ")");
        bulkReview.setEnabled(toReview > 0);
        bulkReview.setVisible(toReview > 0);              // only the actions that apply: no "(0)" buttons
        bulkAccept.setText(I18n.t("Accepter (") + toAnswer + ")");
        bulkAccept.setEnabled(toAnswer > 0);
        bulkAccept.setVisible(toAnswer > 0);
        bulkRefuse.setText(I18n.t("Refuser (") + toAnswer + ")");
        bulkRefuse.setEnabled(toAnswer > 0);
        bulkRefuse.setVisible(toAnswer > 0);
        for (JButton b : new JButton[]{bulkReview, bulkAccept, bulkRefuse}) SelectionBar.resize(b);
        revalidate();
        repaint();
        table.getTableHeader().repaint();
    }

    /** Which changes are possible: new -> in review; new or in review -> accepted / refused. */
    private static boolean allowed(RequestStatus from, RequestStatus to) {
        if (to == RequestStatus.IN_REVIEW) return from == RequestStatus.NEW;
        if (to == RequestStatus.ACCEPTED || to == RequestStatus.REJECTED) {
            return from == RequestStatus.NEW || from == RequestStatus.IN_REVIEW;
        }
        return false;
    }

    // ---------- Bulk bar and bulk actions ----------

    private JPanel buildBulkBar() {
        bulkRefuse.addActionListener(e -> bulk(RequestStatus.REJECTED));
        bulkReview.addActionListener(e -> bulk(RequestStatus.IN_REVIEW));
        bulkAccept.addActionListener(e -> bulk(RequestStatus.ACCEPTED));
        bulkClear.addActionListener(e -> {
            checkedIds.clear();
            updateChecked();
        });
        return selectionBar;
    }

    private void bulk(RequestStatus target) {
        List<Request> sel = checked();
        List<Request> ok = sel.stream().filter(r -> allowed(r.status(), target)).toList();
        if (ok.isEmpty()) return;

        String reply = null;
        if (target != RequestStatus.IN_REVIEW) {
            reply = askReply(target == RequestStatus.ACCEPTED ? I18n.t("Accepter") : I18n.t("Refuser"), ok.size());
            if (reply == null) return;                       // cancelled
            if (reply.isEmpty()) {
                setMessage(I18n.t("Écrivez d'abord une réponse pour les étudiants."), true);
                return;
            }
            if (reply.length() > 2000) {
                setMessage(I18n.t("La réponse est trop longue (2000 caractères maximum)."), true);
                return;
            }
        }
        final String text = reply;
        final int skipped = sel.size() - ok.size();
        final Request current = selected();
        bulkReview.setEnabled(false);
        bulkAccept.setEnabled(false);
        bulkRefuse.setEnabled(false);
        new SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() throws Exception {
                int done = 0;
                for (Request r : ok) {
                    dao.respond(r.id(), serviceId, target, text);
                    done++;
                }
                return done;
            }
            @Override protected void done() {
                checkedIds.clear();
                try {
                    int done = get();
                    reload(current == null ? null : current.id());
                    String msg = done + (done > 1 ? I18n.t(" demandes") : I18n.t(" demande")) + " → "
                            + target.label().toLowerCase(I18n.locale()) + ".";
                    if (skipped > 0) msg += " " + skipped + I18n.t(" ignorée") + (skipped > 1 ? "s" : "") + I18n.t(" (déjà traitée).");
                    setMessage(msg, false);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    reload(current == null ? null : current.id());
                    setMessage(I18n.t("La mise à jour a échoué."), true);
                }
                updateChecked();
            }
        }.execute();
    }

    /** Asks for one reply sent to every student; null = cancelled, "" = left empty. */
    private String askReply(String verb, int count) {
        JTextArea area = new JTextArea(5, 38);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(Theme.BODY);
        area.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.add(new JLabel("<html>" + verb + " " + count + (count > 1 ? I18n.t(" demandes") : I18n.t(" demande"))
                + I18n.t(".<br>Cette réponse sera envoyée à chaque étudiant :</html>")), BorderLayout.NORTH);
        p.add(new JScrollPane(area), BorderLayout.CENTER);
        int res = JOptionPane.showConfirmDialog(this, p, verb + I18n.t(" la sélection"),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        return res == JOptionPane.OK_OPTION ? area.getText().trim() : null;
    }

    // ---------- The selected request (right column) ----------
    private RoundedPanel detailCard() {
        RoundedPanel card = new RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new BorderLayout());
        card.add(detailBody, BorderLayout.CENTER);
        detailBody.setOpaque(false);

        // nothing selected
        JPanel empty = new JPanel(new java.awt.GridBagLayout());
        empty.setOpaque(false);
        JPanel ew = ApptParts.column();
        ApptParts.Glyph g = new ApptParts.Glyph(ApptParts.Glyph.DOC);
        JComponent icon = ApptParts.circled(g);
        icon.setAlignmentX(Component.CENTER_ALIGNMENT);
        ew.add(icon);
        ew.add(Box.createVerticalStrut(12));
        JLabel t1 = ApptParts.label(I18n.t("Sélectionnez une demande"), Theme.font(Font.BOLD, 16), Theme.DARK);
        t1.setAlignmentX(Component.CENTER_ALIGNMENT);
        ew.add(t1);
        ew.add(Box.createVerticalStrut(4));
        JLabel t2 = ApptParts.label(I18n.t("Son message et votre réponse s'affichent ici."), Theme.font(Font.PLAIN, 13), Theme.MUTED);
        t2.setAlignmentX(Component.CENTER_ALIGNMENT);
        ew.add(t2);
        empty.add(ew);
        detailBody.add(empty, "empty");

        // one request
        JPanel full = new JPanel(new BorderLayout(0, 14));
        full.setOpaque(false);
        full.setBorder(BorderFactory.createEmptyBorder(20, 22, 20, 22));
        JPanel head = ApptParts.column();
        detailPill.setOpaque(false);
        detailPill.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.add(detailPill);
        head.add(Box.createVerticalStrut(10));
        titleText.setFont(Theme.font(Font.BOLD, 18));
        titleText.setForeground(Theme.DARK);
        titleText.setOpaque(false);
        titleText.setEditable(false);
        titleText.setFocusable(false);
        titleText.setLineWrap(true);
        titleText.setWrapStyleWord(true);
        titleText.setBorder(null);
        titleText.setHighlighter(null);
        titleText.setComponentOrientation(I18n.orientation());
        titleText.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.add(titleText);
        head.add(Box.createVerticalStrut(6));
        detailWho.setFont(Theme.font(Font.BOLD, 13));
        detailWho.setForeground(Theme.DARK);
        detailWho.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.add(detailWho);
        detailMeta.setFont(Theme.font(Font.PLAIN, 12));
        detailMeta.setForeground(Theme.MUTED);
        detailMeta.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.add(detailMeta);
        full.add(head, BorderLayout.NORTH);

        JPanel middle = new JPanel(new java.awt.GridLayout(2, 1, 0, 12));
        middle.setOpaque(false);
        // the student's message, in a soft bubble
        detailText.setEditable(false);
        ((javax.swing.text.DefaultCaret) detailText.getCaret()).setUpdatePolicy(javax.swing.text.DefaultCaret.NEVER_UPDATE);   // read-only: setting the text must not scroll the page
        detailText.setLineWrap(true);
        detailText.setWrapStyleWord(true);
        detailText.setFont(Theme.BODY);
        detailText.setForeground(Theme.DARK);
        detailText.setOpaque(false);
        detailText.setBorder(BorderFactory.createEmptyBorder());
        RoundedPanel bubble = new RoundedPanel(14, Theme.isDark() ? Theme.SOFT : Theme.CREAM, null);
        bubble.setLayout(new BorderLayout());
        bubble.setBorder(BorderFactory.createEmptyBorder(12, 14, 12, 14));
        JScrollPane scroll = new JScrollPane(detailText);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        bubble.add(scroll, BorderLayout.CENTER);
        middle.add(bubble);

        JPanel reply = new JPanel(new BorderLayout(0, 6));
        reply.setOpaque(false);
        replyLabel.setFont(Theme.font(Font.BOLD, 13));
        replyLabel.setForeground(Theme.DARK);
        reply.add(replyLabel, BorderLayout.NORTH);
        replyArea.setLineWrap(true);
        replyArea.getAccessibleContext().setAccessibleName(I18n.t("Votre réponse à l'étudiant"));
        replyArea.setWrapStyleWord(true);
        replyArea.setFont(Theme.BODY);
        replyArea.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        replyArea.putClientProperty("JTextArea.placeholderText", I18n.t("Écrivez une réponse (facultatif)…"));
        JScrollPane replyScroll = new JScrollPane(replyArea);
        replyScroll.putClientProperty("FlatLaf.style", "arc: 12");
        reply.add(replyScroll, BorderLayout.CENTER);
        middle.add(reply);
        full.add(middle, BorderLayout.CENTER);

        // what to do with it
        actAccept.addActionListener(e -> changeStatus(RequestStatus.ACCEPTED));
        actReview.addActionListener(e -> changeStatus(RequestStatus.IN_REVIEW));
        actRefuse.addActionListener(e -> changeStatus(RequestStatus.REJECTED));
        actRefuse.setForeground(Theme.ERROR);
        actOpen.addActionListener(e -> openSelected());
        JPanel acts = new JPanel(new java.awt.GridLayout(3, 1, 0, 8));
        acts.setOpaque(false);
        JPanel decide = new JPanel(new java.awt.GridLayout(1, 2, 8, 0));
        decide.setOpaque(false);
        decide.add(actAccept);
        decide.add(actRefuse);
        acts.add(decide);
        acts.add(actReview);
        acts.add(actOpen);
        full.add(acts, BorderLayout.SOUTH);
        detailBody.add(full, "full");
        return card;
    }

    private void showDetail() {
        Request r = selected();
        java.awt.CardLayout cards = (java.awt.CardLayout) detailBody.getLayout();
        if (r == null) {
            cards.show(detailBody, "empty");
            replyArea.setText("");
            replyArea.setEditable(false);
            return;
        }
        cards.show(detailBody, "full");
        detailPill.removeAll();
        detailPill.add(new ApptParts.Pill(r.status().label(), statusColor(r.status())));
        detailPill.revalidate();
        titleText.setText(r.subject());
        titleText.getAccessibleContext().setAccessibleName(r.subject());
        detailWho.setText(r.studentName());
        detailMeta.setText(I18n.f("Reçue le {0}", r.createdAt().format(DATE_TIME)) + "  ·  " + ApptParts.relative(r.createdAt().toLocalDate()));
        detailText.setText(r.message());
        detailText.setCaretPosition(0);

        boolean open = r.status() == RequestStatus.NEW || r.status() == RequestStatus.IN_REVIEW;
        replyLabel.setText(open ? I18n.t("Votre réponse à l'étudiant") : I18n.t("Réponse envoyée à l'étudiant"));
        replyArea.setText(r.response() == null ? "" : r.response());
        replyArea.setCaretPosition(0);
        replyArea.setEditable(open);
        replyArea.setBackground(open ? Theme.SURFACE : (Theme.isDark() ? Theme.SOFT : Theme.CREAM));
        actAccept.setEnabled(allowed(r.status(), RequestStatus.ACCEPTED));
        actReview.setEnabled(allowed(r.status(), RequestStatus.IN_REVIEW));
        actRefuse.setEnabled(allowed(r.status(), RequestStatus.REJECTED));
    }

    private static Color statusColor(RequestStatus s) {
        return switch (s) {
            case NEW -> Theme.PRIMARY;
            case IN_REVIEW -> Theme.WARNING;
            case ACCEPTED -> Theme.SUCCESS;
            default -> Theme.ERROR;
        };
    }

    private void openSelected() {
        Request r = selected();
        if (r == null) {
            setMessage(I18n.t("Sélectionnez d'abord une demande dans la liste."), true);
            return;
        }
        onOpen.accept(r);
    }

    private Request selected() {
        int viewRow = table.getSelectedRow();
        if (viewRow < 0) return null;
        return data.get(table.convertRowIndexToModel(viewRow));
    }

    // ---------- Data ----------
    private void applyFilter() {
        String t = search.getText().trim();
        List<RowFilter<DefaultTableModel, Integer>> parts = new ArrayList<>();
        if (!t.isEmpty()) parts.add(RowFilter.regexFilter("(?i)" + Pattern.quote(t), 2, 3));
        if (statusFilter != null) {
            RequestStatus want = statusFilter;
            parts.add(new RowFilter<>() {
                @Override public boolean include(Entry<? extends DefaultTableModel, ? extends Integer> e) {
                    return e.getValue(4) == want;
                }
            });
        }
        sorter.setRowFilter(parts.isEmpty() ? null : RowFilter.andFilter(parts));
        int shown = table.getRowCount();
        listTitle.setText(data.isEmpty() ? " " : shown == data.size()
                ? I18n.f("{0} demandes", data.size()) : I18n.f("{0} sur {1} demandes", shown, data.size()));
        updateChecked();
    }

    /** Reloads the list; if keepId is given, selects that request again afterwards. */
    private void reload(Integer keepId) {
        new SwingWorker<List<Request>, Void>() {
            @Override protected List<Request> doInBackground() throws Exception {
                return dao.findByService(serviceId);
            }
            @Override protected void done() {
                try {
                    data = get();
                    fillTable();
                    if (keepId != null) reselect(keepId);
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("Impossible de charger les demandes."), true);
                }
            }
        }.execute();
    }

    private void fillTable() {
        Set<Integer> existing = new HashSet<>();
        for (Request r : data) existing.add(r.id());
        checkedIds.retainAll(existing);
        if (dateAscending != null) {                     // the "Reçue le" header: oldest or newest first
            data = new ArrayList<>(data);
            java.util.Comparator<Request> byDate = java.util.Comparator.comparing(Request::createdAt);
            data.sort(dateAscending ? byDate : byDate.reversed());
        }
        model.setRowCount(0);
        for (Request r : data) {
            model.addRow(new Object[]{"", r.createdAt(), new PersonCell.Person(r.studentId(), r.studentName(), r.subject()),
                    r.subject(), r.status()});
        }
        PersonCell.loadPhotos(table, 2);
        tiles[0].set(String.valueOf(count(RequestStatus.NEW)), I18n.t("à lire"));
        tiles[1].set(String.valueOf(count(RequestStatus.IN_REVIEW)), I18n.t("en attente d'une décision"));
        tiles[2].set(String.valueOf(count(RequestStatus.ACCEPTED)), I18n.t("demandes acceptées"));
        tiles[3].set(String.valueOf(count(RequestStatus.REJECTED)), I18n.t("demandes refusées"));
        applyFilter();
        if (data.isEmpty()) {
            message.setText(I18n.t("Aucune demande pour le moment."));
            message.setForeground(Theme.MUTED);
        }
        updateChecked();
    }

    private long count(RequestStatus s) {
        return data.stream().filter(r -> r.status() == s).count();
    }

    private void reselect(int id) {
        for (int i = 0; i < data.size(); i++) {
            if (data.get(i).id() == id) {
                int viewRow = table.convertRowIndexToView(i);
                if (viewRow >= 0) table.setRowSelectionInterval(viewRow, viewRow);
                return;
            }
        }
    }

    // ---------- Actions ----------
    private void changeStatus(RequestStatus newStatus) {
        Request r = selected();
        if (r == null) {
            setMessage(I18n.t("Sélectionnez d'abord une demande dans la liste."), true);
            return;
        }
        if (r.status() == RequestStatus.ACCEPTED || r.status() == RequestStatus.REJECTED) {
            setMessage(I18n.t("Cette demande est déjà traitée."), true);
            return;
        }
        if (r.status() == newStatus && newStatus != RequestStatus.IN_REVIEW) {
            setMessage(I18n.t("Cette demande est déjà « ") + newStatus.label().toLowerCase() + " ».", true);
            return;
        }
        final String reply = replyArea.getText().trim();
        if ((newStatus == RequestStatus.ACCEPTED || newStatus == RequestStatus.REJECTED) && reply.isEmpty()) {
            setMessage(I18n.t("Écrivez d'abord une réponse à l'étudiant."), true);
            return;
        }
        if (reply.length() > 2000) {
            setMessage(I18n.t("La réponse est trop longue (2000 caractères maximum)."), true);
            return;
        }
        if (newStatus == RequestStatus.ACCEPTED || newStatus == RequestStatus.REJECTED) {
            String verb = newStatus == RequestStatus.ACCEPTED ? I18n.t("Accepter") : I18n.t("Refuser");
            if (JOptionPane.showConfirmDialog(this, verb + I18n.t(" cette demande ?"), I18n.t("Confirmation"),
                    JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) {
                return;
            }
        }
        new SwingWorker<Integer, Void>() {
            @Override protected Integer doInBackground() throws Exception {
                return dao.respond(r.id(), serviceId, newStatus, reply.isEmpty() ? null : reply);
            }
            @Override protected void done() {
                try {
                    get();
                    reload(r.id());
                    setMessage(I18n.t("Demande « ") + r.subject() + " » : " + newStatus.label().toLowerCase() + ".", false);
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
}