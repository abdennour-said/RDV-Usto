package ui.support;

import dao.SupportDao;
import model.Ticket;
import model.TicketStatus;
import model.User;
import ui.common.A11y;
import ui.common.FilterChip;
import ui.common.I18n;
import ui.common.NotificationCenter;
import ui.common.PageHeader;
import ui.common.PersonCell;
import ui.common.ReceiptCheck;
import ui.common.RoundedPanel;
import ui.common.RtlBoxLayout;
import ui.common.TableStyle;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingWorker;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Support "Demandes d'aide": every help request, with four counters, filters (to handle, mine, waiting for
 * the student, solved, all) and a search. A request waiting more than 24 hours for support is marked.
 * Opening a row shows its page ({@link TicketScreen}).
 */
public class TicketsScreen extends JPanel {
    private enum Filter { TODO, MINE, WAITING, RESOLVED, ALL }

    private static String[] COLUMNS() {
        return new String[]{I18n.t("Réf."), I18n.t("Étudiant"), I18n.t("Sujet"), I18n.t("Catégorie"), I18n.t("Statut"),
                I18n.t("Dernière activité"), I18n.t("Pris en charge par")};
    }

    private final User member;
    private final Consumer<Ticket> onOpen;
    private final SupportDao dao = new SupportDao();
    private List<Ticket> data = new ArrayList<>();
    private final List<Ticket> shown = new ArrayList<>();
    private Filter filter = Filter.TODO;
    private final List<FilterChip> chips = new ArrayList<>();
    private final JLabel[] counters = new JLabel[4];
    private final JTextField search = new JTextField();
    private final JLabel empty = SupportUi.label(" ", Theme.font(Font.PLAIN, 13), Theme.MUTED);

    private final DefaultTableModel model = new DefaultTableModel(COLUMNS(), 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable table = new JTable(model);

    public TicketsScreen(User member, Consumer<Ticket> onOpen) {
        this.member = member;
        this.onOpen = onOpen;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        add(new PageHeader(I18n.t("Support / Demandes d'aide"), I18n.t("Demandes d'aide"),
                I18n.t("Les demandes des étudiants, y compris celles transmises par Maw3idi.")));
        add(Box.createVerticalStrut(24));
        add(countersRow());
        add(Box.createVerticalStrut(20));
        add(toolbar());
        add(Box.createVerticalStrut(10));
        add(filters());
        add(Box.createVerticalStrut(12));
        add(tableCard());
        add(Box.createVerticalStrut(10));
        add(empty);
        add(Box.createVerticalGlue());
        reload();
    }

    private JPanel countersRow() {
        String[] labels = {I18n.t("Nouvelles"), I18n.t("En cours"), I18n.t("En attente de l'étudiant"), I18n.t("Résolues")};
        JPanel row = new JPanel(new GridLayout(1, 4, 16, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 96));
        row.setPreferredSize(new Dimension(100, 96));
        for (int i = 0; i < 4; i++) {
            RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
            card.setLayout(new RtlBoxLayout(card, BoxLayout.Y_AXIS));
            card.setBorder(BorderFactory.createEmptyBorder(16, 20, 16, 20));
            card.add(SupportUi.label(labels[i], Theme.font(Font.PLAIN, 13), Theme.MUTED));
            counters[i] = SupportUi.label("0", Theme.font(Font.BOLD, 30), Theme.DARK);
            card.add(counters[i]);
            row.add(card);
        }
        return row;
    }

    /** Search on the leading side, "Actualiser" and "Vérifier un justificatif" on the trailing side. */
    private JPanel toolbar() {
        JPanel bar = new JPanel(new BorderLayout(16, 0));
        bar.setOpaque(false);
        bar.setAlignmentX(Component.LEFT_ALIGNMENT);
        bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        search.putClientProperty("JTextField.placeholderText", I18n.t("Rechercher un étudiant, un sujet ou #0012…"));
        search.putClientProperty("JTextField.padding", new Insets(0, 12, 0, 12));
        search.putClientProperty("JTextField.showClearButton", true);
        search.setFont(Theme.BODY);
        search.setPreferredSize(new Dimension(360, 40));
        search.getAccessibleContext().setAccessibleName(I18n.t("Rechercher une demande"));
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { fill(); }
            @Override public void removeUpdate(DocumentEvent e) { fill(); }
            @Override public void changedUpdate(DocumentEvent e) { fill(); }
        });
        JPanel start = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 1));
        start.setOpaque(false);
        start.add(search);
        bar.add(start, BorderLayout.CENTER);
        JButton verify = SupportUi.button(I18n.t("Vérifier un justificatif"), false);
        verify.addActionListener(e -> ReceiptCheck.show(this, null));
        JButton refresh = SupportUi.button(I18n.t("Actualiser"), false);
        refresh.addActionListener(e -> reload());
        JPanel end = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 1));
        end.setOpaque(false);
        end.add(refresh);
        end.add(verify);
        bar.add(end, BorderLayout.LINE_END);
        return bar;
    }

    private JPanel filters() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        String[] names = {I18n.t("À traiter"), I18n.t("Mes demandes"), I18n.t("En attente"), I18n.t("Résolues"), I18n.t("Toutes")};
        for (int i = 0; i < names.length; i++) {
            Filter f = Filter.values()[i];
            FilterChip chip = new FilterChip(names[i], () -> {
                filter = f;
                for (int k = 0; k < chips.size(); k++) chips.get(k).setSelected(k == f.ordinal());
                fill();
            });
            chip.setSelected(f == filter);
            chips.add(chip);
            row.add(chip);
            row.add(Box.createHorizontalStrut(8));
        }
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        return row;
    }

    private RoundedPanel tableCard() {
        TableStyle.apply(table);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getColumnModel().getColumn(0).setCellRenderer(new TableStyle.TextCell(true));
        table.getColumnModel().getColumn(1).setCellRenderer(new PersonCell());
        for (int c : new int[]{2, 3, 5, 6}) table.getColumnModel().getColumn(c).setCellRenderer(new TableStyle.TextCell(false));
        table.getColumnModel().getColumn(4).setCellRenderer(new SupportUi.StatusCell());
        int[] widths = {84, 210, 300, 130, 150, 120, 150};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        table.getColumnModel().getColumn(0).setMinWidth(84);           // "#0012" is never cut
        table.getColumnModel().getColumn(1).setMinWidth(190);
        A11y.tableKeys(table, I18n.t("Liste des demandes d'aide"), row -> openRow(row), null);
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                int row = table.rowAtPoint(e.getPoint());
                if (row >= 0 && e.getClickCount() >= 1) openRow(row);
            }
        });
        table.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        return TableStyle.flowCard(table);
    }

    private void openRow(int viewRow) {
        if (viewRow >= 0 && viewRow < shown.size()) onOpen.accept(shown.get(viewRow));
    }

    private void reload() {
        new SwingWorker<List<Ticket>, Void>() {
            @Override protected List<Ticket> doInBackground() throws Exception { return dao.all(); }
            @Override protected void done() {
                try {
                    data = get();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    data = new ArrayList<>();
                    empty.setForeground(Theme.ERROR);
                    empty.setText(I18n.t("Impossible de charger les demandes. Vérifiez la connexion à la base de données."));
                }
                int[] n = new int[4];
                for (Ticket t : data) n[t.status().ordinal()]++;
                for (int i = 0; i < 4; i++) counters[i].setText(String.valueOf(n[i]));
                fill();
            }
        }.execute();
    }

    private boolean matches(Ticket t) {
        boolean byFilter = switch (filter) {
            case TODO -> t.status() == TicketStatus.NEW || t.status() == TicketStatus.IN_PROGRESS;
            case MINE -> t.assignedTo() != null && t.assignedTo() == member.id() && t.status().open();
            case WAITING -> t.status() == TicketStatus.WAITING;
            case RESOLVED -> t.status() == TicketStatus.RESOLVED;
            case ALL -> true;
        };
        if (!byFilter) return false;
        String q = search.getText().strip().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return true;
        return t.studentName().toLowerCase(Locale.ROOT).contains(q) || t.subject().toLowerCase(Locale.ROOT).contains(q)
                || t.reference().toLowerCase(Locale.ROOT).contains(q) || t.studentEmail().toLowerCase(Locale.ROOT).contains(q);
    }

    private void fill() {
        model.setRowCount(0);
        shown.clear();
        for (Ticket t : data) {
            if (!matches(t)) continue;
            shown.add(t);
            String subject = t.subject() + (t.fromAssistant() ? "  · " + I18n.t("via Maw3idi") : "");
            model.addRow(new Object[]{t.reference(), new PersonCell.Person(t.studentId(), t.studentName()), subject,
                    t.category().label(), t.status(), activity(t), t.assignedName() == null ? "—" : t.assignedName()});
        }
        PersonCell.loadPhotos(table, 1);
        empty.setForeground(Theme.MUTED);
        empty.setText(shown.isEmpty() ? I18n.t("Aucune demande ici.") : " ");
        revalidate();
        repaint();
    }

    /** "il y a 2 h", and "⚠ +24 h" when support has not answered for a day. */
    private static String activity(Ticket t) {
        String when = NotificationCenter.when(t.updatedAt());
        boolean late = t.status().open() && t.status() != TicketStatus.WAITING
                && Duration.between(t.updatedAt(), LocalDateTime.now()).toHours() >= 24;
        return late ? "⚠ " + when : when;
    }
}
