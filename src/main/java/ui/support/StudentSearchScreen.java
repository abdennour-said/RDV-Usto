package ui.support;

import dao.SupportDao;
import dao.SupportDao.StudentFile;
import ui.common.A11y;
import ui.common.I18n;
import ui.common.PageHeader;
import ui.common.PersonCell;
import ui.common.RoundedPanel;
import ui.common.RtlBoxLayout;
import ui.common.TableStyle;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Support "Dossiers étudiants": find a student by name, e-mail, student number or appointment reference
 * (results appear while typing), then open their file ({@link StudentFileScreen}).
 */
public class StudentSearchScreen extends JPanel {
    private static String last = "";                       // the last search, kept when coming back from a file

    private final IntConsumer onOpen;
    private final SupportDao dao = new SupportDao();
    private final JTextField search = new JTextField();
    private final JLabel info = SupportUi.label(" ", Theme.font(Font.PLAIN, 13), Theme.MUTED);
    private final List<StudentFile> found = new ArrayList<>();
    private final DefaultTableModel model = new DefaultTableModel(
            new String[]{I18n.t("Étudiant"), I18n.t("E-mail"), I18n.t("Matricule"), I18n.t("État du compte")}, 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable table = new JTable(model);
    private final Timer debounce = new Timer(300, e -> run());
    private int generation;                                 // only the newest search fills the table

    public StudentSearchScreen(IntConsumer onOpen) {
        this.onOpen = onOpen;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));
        add(new PageHeader(I18n.t("Support / Dossiers étudiants"), I18n.t("Dossiers étudiants"),
                I18n.t("Retrouvez un étudiant pour comprendre son problème : compte, rendez-vous, notifications.")));
        add(Box.createVerticalStrut(24));

        search.putClientProperty("JTextField.placeholderText", I18n.t("Nom, e-mail, matricule ou référence (RDV-0013)…"));
        search.putClientProperty("JTextField.padding", new Insets(0, 14, 0, 14));
        search.putClientProperty("JTextField.showClearButton", true);
        search.setFont(Theme.font(Font.PLAIN, 16));
        search.setAlignmentX(Component.LEFT_ALIGNMENT);
        search.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        search.setPreferredSize(new Dimension(500, 48));
        search.getAccessibleContext().setAccessibleName(I18n.t("Rechercher un étudiant"));
        debounce.setRepeats(false);
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { debounce.restart(); }
            @Override public void removeUpdate(DocumentEvent e) { debounce.restart(); }
            @Override public void changedUpdate(DocumentEvent e) { debounce.restart(); }
        });
        search.addActionListener(e -> {                     // Entrée: the first result, or run now
            if (found.size() == 1) onOpen.accept(found.get(0).id());
            else run();
        });
        add(search);
        add(Box.createVerticalStrut(10));
        add(info);
        add(Box.createVerticalStrut(10));

        TableStyle.apply(table);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getColumnModel().getColumn(0).setCellRenderer(new PersonCell());
        for (int c = 1; c < 4; c++) table.getColumnModel().getColumn(c).setCellRenderer(new TableStyle.TextCell(c == 3));
        int[] widths = {240, 260, 140, 200};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        A11y.tableKeys(table, I18n.t("Étudiants trouvés"), this::open, null);
        table.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { open(table.rowAtPoint(e.getPoint())); }
        });
        RoundedPanel card = TableStyle.flowCard(table);
        add(card);
        add(Box.createVerticalGlue());

        search.setText(last);
        if (last.isBlank()) info.setText(I18n.t("Tapez au moins 2 caractères."));
        SwingUtilities.invokeLater(search::requestFocusInWindow);
    }

    private void open(int row) {
        if (row >= 0 && row < found.size()) onOpen.accept(found.get(row).id());
    }

    private void run() {
        String q = search.getText().strip();
        last = q;
        int mine = ++generation;
        if (q.length() < 2) {
            found.clear();
            model.setRowCount(0);
            info.setText(I18n.t("Tapez au moins 2 caractères."));
            return;
        }
        info.setText(I18n.t("Recherche…"));
        new SwingWorker<List<StudentFile>, Void>() {
            @Override protected List<StudentFile> doInBackground() throws Exception { return dao.searchStudents(q); }
            @Override protected void done() {
                if (mine != generation) return;
                found.clear();
                model.setRowCount(0);
                try {
                    found.addAll(get());
                    for (StudentFile s : found) {
                        model.addRow(new Object[]{new PersonCell.Person(s.id(), s.fullName()), s.email(),
                                s.studentNumber() == null ? "—" : s.studentNumber(), accountState(s)});
                    }
                    PersonCell.loadPhotos(table, 0);
                    info.setText(found.isEmpty() ? I18n.t("Aucun étudiant trouvé.")
                            : I18n.f("{0} étudiant(s) trouvé(s). Cliquez pour ouvrir le dossier.", found.size()));
                } catch (Exception ex) {
                    ex.printStackTrace();
                    info.setText(I18n.t("La recherche a échoué. Vérifiez la connexion à la base de données."));
                }
                revalidate();
                repaint();
            }
        }.execute();
    }

    static String accountState(StudentFile s) {
        if (!s.active()) return I18n.t("Désactivé");
        if (s.locked()) return I18n.t("Bloqué");
        if (s.mustChangePassword()) return I18n.t("Mot de passe temporaire");
        return I18n.t("Actif");
    }
}
