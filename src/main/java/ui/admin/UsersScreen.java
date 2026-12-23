package ui.admin;

import ui.common.DashTile;
import ui.common.ApptParts;
import ui.common.A11y;
import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.AdminDao;
import dao.DepartmentDao;
import model.Department;
import dao.AdminDao.UserRow;
import dao.AuditDao;
import model.Role;
import model.Service;
import model.User;
import ui.common.Buttons;
import ui.common.RoundedPanel;
import ui.common.StatusChip;
import ui.common.TableStyle;
import ui.common.PersonCell;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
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
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseMotionAdapter;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Administrator screen "Gestion des utilisateurs": search, filter, add and edit accounts. */
public class UsersScreen extends JPanel {
    private static final Color RED = Theme.ERROR;
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private static String[] COLUMNS() { return new String[]{I18n.t("Utilisateur"), I18n.t("E-mail"), I18n.t("Rôle"), I18n.t("Statut"), I18n.t("Action")}; }   // translated each time (language can change)
    private static String[] ROLE_NAMES() { return new String[]{I18n.t("Étudiant"), I18n.t("Responsable"), I18n.t("Responsable de département"), I18n.t("Administrateur"), I18n.t("Support")}; }   // translated each time (language can change)
    private static final Role[] ROLES = {Role.STUDENT, Role.MANAGER, Role.DEPT_MANAGER, Role.ADMIN, Role.SUPPORT};
    private static final int ACTION_COLUMN = 4;

    private record Loaded(List<UserRow> users, List<Service> services) {}

    private final User admin;
    private final AdminDao adminDao = new AdminDao();
    private final AuditDao auditDao = new AuditDao();

    private List<UserRow> users = List.of();
    private List<UserRow> shown = List.of();
    private List<Service> services = new ArrayList<>();
    private UserRow editing;            // null while creating a new account

    private final DefaultTableModel model = new DefaultTableModel(COLUMNS(), 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable table = new JTable(model);

    private final JTextField search = new JTextField();
    private final JComboBox<String> roleFilter = new JComboBox<>(
            new String[]{I18n.t("Tous les rôles"), I18n.t("Étudiants"), I18n.t("Responsables"), I18n.t("Responsables de département"), I18n.t("Administrateurs"), I18n.t("Support")});
    private final JComboBox<String> statusFilter = new JComboBox<>(
            new String[]{I18n.t("Tous les statuts"), I18n.t("Actifs"), I18n.t("Inactifs")});
    private final JLabel countLabel = new JLabel(" ");
    private final DashTile[] tiles = new DashTile[4];
    private ui.common.Segmented statusSwitch;

    private final RoundedPanel editor = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
    private final JLabel editorTitle = new JLabel(I18n.t("Ajouter un utilisateur"));
    private final JTextField nameField = new JTextField();
    private final JTextField emailField = new JTextField();
    private final JComboBox<String> roleBox = new JComboBox<>(ROLE_NAMES());
    private final JComboBox<String> serviceBox = new JComboBox<>();
    /** Department of a student or a department manager; item 0 = none. */
    private final JComboBox<String> deptBox = new JComboBox<>();
    private List<Department> departments = new ArrayList<>();
    private final JComboBox<String> activeBox = new JComboBox<>(new String[]{I18n.t("Actif"), I18n.t("Inactif")});
    private final JPasswordField passwordField = new JPasswordField();
    private final JLabel passwordLabel = new JLabel(I18n.t("Mot de passe *"));
    private final JLabel selfNote = new JLabel(" ");
    private final CredentialsPanel credentials = new CredentialsPanel();
    private final JLabel formMessage = new JLabel(" ");
    private final JButton saveBtn = Buttons.primary(I18n.t("Enregistrer"));
    private final JLabel message = new JLabel(" ");

    public UsersScreen(User admin) {
        this.admin = admin;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        JPanel head = new JPanel(new BorderLayout(16, 0));
        head.setOpaque(false);
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        JPanel words = new JPanel();
        words.setOpaque(false);
        words.setLayout(new RtlBoxLayout(words, BoxLayout.Y_AXIS));
        words.add(label(I18n.t("Gestion des utilisateurs"), Theme.font(Font.BOLD, 32), Theme.DARK));   // large title, as on every page (no breadcrumb)
        words.add(Box.createVerticalStrut(6));
        words.add(label(I18n.t("Gérez les comptes et leurs autorisations."), Theme.font(Font.PLAIN, 15), Theme.MUTED));
        head.add(words, BorderLayout.CENTER);
        JButton addUser = Buttons.primary(I18n.t("+ Ajouter un utilisateur"));
        addUser.setPreferredSize(new Dimension(addUser.getPreferredSize().width + 8, 42));
        addUser.addActionListener(e -> openEditor(null));
        JPanel addBox = new JPanel(new GridBagLayout());
        addBox.setOpaque(false);
        addBox.add(addUser);
        head.add(addBox, BorderLayout.LINE_END);
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, head.getPreferredSize().height));
        add(head);
        add(Box.createVerticalStrut(20));
        add(tilesRow());
        add(Box.createVerticalStrut(18));
        add(toolbar());
        add(Box.createVerticalStrut(16));
        add(buildEditor());
        add(Box.createVerticalStrut(16));
        add(tableCard());
        add(Box.createVerticalStrut(8));
        message.setFont(Theme.font(Font.PLAIN, 13));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(message);

        reload();
    }

    // =====================================================================
    // Layout
    // =====================================================================
    /** One tile per kind of account; a click shows only those accounts (a second click shows them all again). */
    private JPanel tilesRow() {
        JPanel row = new JPanel(new GridLayout(1, 4, 16, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        tiles[0] = new DashTile(ApptParts.Glyph.PERSON, Theme.PRIMARY, I18n.t("Étudiants"), () -> pickRole(1));
        tiles[1] = new DashTile(ApptParts.Glyph.TAG, Theme.SUCCESS, I18n.t("Responsables"), () -> pickRole(2));
        tiles[2] = new DashTile(ApptParts.Glyph.CHECK, Theme.ACCENT, I18n.t("Administrateurs"), () -> pickRole(4));
        tiles[3] = new DashTile(ApptParts.Glyph.CLOCK, Theme.ERROR, I18n.t("Inactifs"), () -> {
            statusSwitch.setSelected(statusSwitch.selected() == 2 ? 0 : 2);
            statusFilter.setSelectedIndex(statusSwitch.selected());
        });
        for (DashTile t : tiles) row.add(t);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private void pickRole(int index) {
        roleFilter.setSelectedIndex(roleFilter.getSelectedIndex() == index ? 0 : index);
    }

    private JPanel toolbar() {
        JPanel card = new JPanel(new BorderLayout(12, 0));
        card.setOpaque(false);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        search.putClientProperty("JTextField.placeholderText", I18n.t("Rechercher un utilisateur…"));
        search.putClientProperty("JTextField.padding", new Insets(0, 14, 0, 14));
        search.putClientProperty("JTextField.showClearButton", true);
        search.getAccessibleContext().setAccessibleName(I18n.t("Rechercher un utilisateur…"));
        search.setFont(Theme.BODY);
        search.setBackground(Theme.SURFACE);
        search.setPreferredSize(new Dimension(300, 40));
        roleFilter.setFont(Theme.BODY);
        roleFilter.setPreferredSize(new Dimension(220, 40));
        statusSwitch = new ui.common.Segmented(new String[]{I18n.t("Tous"), I18n.t("Actifs"), I18n.t("Inactifs")}, 0,
                k -> statusFilter.setSelectedIndex(k));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEADING, 12, 0));
        left.setOpaque(false);
        left.add(search);
        left.add(roleFilter);
        left.add(statusSwitch);
        card.add(left, BorderLayout.LINE_START);
        countLabel.setFont(Theme.font(Font.PLAIN, 13));
        countLabel.setForeground(Theme.MUTED);
        card.add(countLabel, BorderLayout.LINE_END);

        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e)  { applyFilter(); }
            @Override public void removeUpdate(DocumentEvent e)  { applyFilter(); }
            @Override public void changedUpdate(DocumentEvent e) { applyFilter(); }
        });
        roleFilter.addActionListener(e -> applyFilter());
        statusFilter.addActionListener(e -> applyFilter());

        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
        return card;
    }

    private RoundedPanel buildEditor() {
        editor.setLayout(new RtlBoxLayout(editor, BoxLayout.Y_AXIS));
        editor.setBorder(BorderFactory.createEmptyBorder(20, 24, 18, 24));
        editor.setAlignmentX(Component.LEFT_ALIGNMENT);

        editorTitle.setFont(Theme.font(Font.BOLD, 18));
        editorTitle.setForeground(Theme.DARK);
        editorTitle.setAlignmentX(Component.LEFT_ALIGNMENT);
        editor.add(editorTitle);
        editor.add(Box.createVerticalStrut(14));

        nameField.setFont(Theme.BODY);
        emailField.setFont(Theme.BODY);
        passwordField.setFont(Theme.BODY);
        for (JTextField f : new JTextField[]{nameField, emailField, passwordField}) {
            f.putClientProperty("JTextField.padding", new Insets(0, 14, 0, 14));
            f.setBackground(Theme.CREAM);
        }
        nameField.putClientProperty("JTextField.placeholderText", I18n.t("Prénom et nom"));
        emailField.putClientProperty("JTextField.placeholderText", "nom@usto.dz");
        passwordField.putClientProperty("JTextField.placeholderText", I18n.t("8 caractères minimum"));
        roleBox.setFont(Theme.BODY);
        serviceBox.setFont(Theme.BODY);
        activeBox.setFont(Theme.BODY);
        roleBox.addActionListener(e -> {
            serviceBox.setEnabled(roleBox.getSelectedIndex() == 1);
            deptBox.setEnabled(roleBox.getSelectedIndex() >= 0 && needsDepartment(ROLES[roleBox.getSelectedIndex()]));
        });
        deptBox.setFont(Theme.BODY);

        JPanel row1 = new JPanel(new GridLayout(1, 3, 16, 0));
        row1.setOpaque(false);
        row1.setAlignmentX(Component.LEFT_ALIGNMENT);
        row1.add(field(label(I18n.t("Nom complet *"), Theme.font(Font.BOLD, 13), Theme.DARK), nameField));
        row1.add(field(label(I18n.t("E-mail *"), Theme.font(Font.BOLD, 13), Theme.DARK), emailField));
        row1.add(field(label(I18n.t("Rôle *"), Theme.font(Font.BOLD, 13), Theme.DARK), roleBox));
        row1.setMaximumSize(new Dimension(Integer.MAX_VALUE, row1.getPreferredSize().height));
        editor.add(row1);
        editor.add(Box.createVerticalStrut(12));

        passwordLabel.setFont(Theme.font(Font.BOLD, 13));
        passwordLabel.setForeground(Theme.DARK);
        JPanel row2 = new JPanel(new GridLayout(1, 4, 16, 0));
        row2.setOpaque(false);
        row2.setAlignmentX(Component.LEFT_ALIGNMENT);
        row2.add(field(label(I18n.t("Service (responsables)"), Theme.font(Font.BOLD, 13), Theme.DARK), serviceBox));
        row2.add(field(label(I18n.t("Département"), Theme.font(Font.BOLD, 13), Theme.DARK), deptBox));
        row2.add(field(label(I18n.t("Statut"), Theme.font(Font.BOLD, 13), Theme.DARK), activeBox));
        row2.add(field(passwordLabel, passwordField));
        row2.setMaximumSize(new Dimension(Integer.MAX_VALUE, row2.getPreferredSize().height));
        editor.add(row2);
        editor.add(Box.createVerticalStrut(10));

        editor.add(credentials);
        selfNote.setFont(Theme.font(Font.PLAIN, 12));
        selfNote.setForeground(Theme.MUTED);
        selfNote.setAlignmentX(Component.LEFT_ALIGNMENT);
        editor.add(selfNote);
        formMessage.setFont(Theme.font(Font.PLAIN, 13));
        formMessage.setAlignmentX(Component.LEFT_ALIGNMENT);
        editor.add(formMessage);
        editor.add(Box.createVerticalStrut(8));

        saveBtn.setPreferredSize(new Dimension(saveBtn.getPreferredSize().width, 42));
        JButton cancel = Buttons.secondary(I18n.t("Annuler"));
        cancel.setPreferredSize(new Dimension(cancel.getPreferredSize().width, 42));
        saveBtn.addActionListener(e -> save());
        cancel.addActionListener(e -> closeEditor());
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 10, 0));
        buttons.setOpaque(false);
        buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
        buttons.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        buttons.add(saveBtn);
        buttons.add(cancel);
        editor.add(buttons);

        editor.setMaximumSize(new Dimension(Integer.MAX_VALUE, editor.getPreferredSize().height));
        editor.setVisible(false);
        return editor;
    }

    private static JPanel field(JLabel title, JComponent input) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(title);
        p.add(Box.createVerticalStrut(6));
        input.setAlignmentX(Component.LEFT_ALIGNMENT);
        input.setPreferredSize(new Dimension(100, 42));
        input.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        p.add(input);
        return p;
    }

    private RoundedPanel tableCard() {
        TableStyle.apply(table);
        table.getColumnModel().getColumn(0).setCellRenderer(new PersonCell());          // photo + name
        table.getColumnModel().getColumn(1).setCellRenderer(new TableStyle.TextCell(false));
        table.getColumnModel().getColumn(2).setCellRenderer(new RoleCell());
        table.getColumnModel().getColumn(3).setCellRenderer(new ActiveCell());
        table.getColumnModel().getColumn(ACTION_COLUMN).setCellRenderer(new EditCell());
        int[] widths = {220, 220, 220, 100, 120};   // "Responsable de département" fits
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);

        A11y.tableKeys(table, I18n.t("Liste des utilisateurs"), row -> { if (row < shown.size()) openEditor(shown.get(row)); }, null);
        roleFilter.getAccessibleContext().setAccessibleName(I18n.t("Filtrer par rôle"));
        statusFilter.getAccessibleContext().setAccessibleName(I18n.t("Filtrer par statut"));
        roleBox.getAccessibleContext().setAccessibleName(I18n.t("Rôle"));
        serviceBox.getAccessibleContext().setAccessibleName(I18n.t("Service"));
        deptBox.getAccessibleContext().setAccessibleName(I18n.t("Département"));
        activeBox.getAccessibleContext().setAccessibleName(I18n.t("Statut du compte"));
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                int row = table.rowAtPoint(e.getPoint());
                int col = table.columnAtPoint(e.getPoint());
                if (row >= 0 && row < shown.size() && col == ACTION_COLUMN) openEditor(shown.get(row));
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
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setPreferredSize(new Dimension(100, 600));         // about 10 people at once
        return card;
    }

    /** The role as a coloured pill: each kind of account has its colour. */
    private static class RoleCell implements TableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean foc, int r, int c) {
            String name = String.valueOf(v);
            if (name.equals(I18n.t("Responsable de département"))) name = I18n.t("Chef de département");   // fits the column
            Color dot = name.equals(I18n.t("Étudiant")) ? Theme.PRIMARY
                    : name.equals(I18n.t("Administrateur")) ? Theme.ACCENT
                    : name.equals(I18n.t("Support")) ? Theme.WARNING : Theme.SUCCESS;
            JPanel p = new JPanel(new GridBagLayout());
            p.setOpaque(true);
            p.setBackground(sel ? t.getSelectionBackground() : t.getBackground());
            GridBagConstraints g = new GridBagConstraints();
            g.anchor = GridBagConstraints.LINE_START;
            g.weightx = 1;
            g.insets = new Insets(0, 12, 0, 0);
            p.add(new ApptParts.Pill(name, dot), g);
            return p;
        }
    }

    /** Green "Actif" / red "Inactif" chip. */
    private static class ActiveCell implements TableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean foc, int r, int c) {
            boolean active = (Boolean) v;
            JPanel p = new JPanel(new GridBagLayout());
            p.setOpaque(true);
            p.setBackground(sel ? t.getSelectionBackground() : t.getBackground());
            GridBagConstraints g = new GridBagConstraints();
            g.anchor = GridBagConstraints.LINE_START;
            g.weightx = 1;
            g.insets = new Insets(0, 16, 0, 0);
            p.add(new ApptParts.Pill(active ? I18n.t("Actif") : I18n.t("Inactif"), active ? Theme.SUCCESS : RED), g);
            return p;
        }
    }

    /** Outlined "Modifier" button look (the click is handled by the table). */
    private static class EditCell implements TableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean foc, int r, int c) {
            JLabel b = new JLabel(I18n.t("Modifier"), SwingConstants.CENTER);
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
        new SwingWorker<Loaded, Void>() {
            @Override protected Loaded doInBackground() throws Exception {
                departmentsLoaded = new DepartmentDao().all();
                return new Loaded(adminDao.users(), adminDao.allServices());
            }
            @Override protected void done() {
                try {
                    Loaded l = get();
                    users = l.users();
                    services = l.services();
                    serviceBox.removeAllItems();
                    for (Service s : services) serviceBox.addItem(s.name());
                    departments = departmentsLoaded;
                    deptBox.removeAllItems();
                    deptBox.addItem(I18n.t("— Aucun —"));
                    for (Department d : departments) deptBox.addItem(d.name() + (d.active() ? "" : I18n.t(" (inactif)")));
                    applyFilter();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("Impossible de charger les utilisateurs."), true);
                }
            }
        }.execute();
    }

    private void applyFilter() {
        String q = search.getText().trim().toLowerCase(I18n.locale());
        int ri = roleFilter.getSelectedIndex();
        int si = statusFilter.getSelectedIndex();
        shown = users.stream()
                .filter(u -> q.isEmpty() || (u.fullName() + " " + u.email()).toLowerCase(I18n.locale()).contains(q))
                .filter(u -> ri <= 0 || u.role() == ROLES[ri - 1])
                .filter(u -> si <= 0 || (si == 1) == u.active())
                .toList();
        model.setRowCount(0);
        for (UserRow u : shown) {
            model.addRow(new Object[]{new PersonCell.Person(u.id(), u.fullName()), u.email(), roleName(u.role()), u.active(), I18n.t("Modifier")});
        }
        PersonCell.loadPhotos(table, 0);
        countLabel.setText(shown.size() + (shown.size() > 1 ? I18n.t(" utilisateurs") : I18n.t(" utilisateur"))
                + (shown.size() == users.size() ? "" : I18n.t(" sur ") + users.size()));
        long students = users.stream().filter(u -> u.role() == Role.STUDENT).count();
        long managers = users.stream().filter(u -> u.role() == Role.MANAGER || u.role() == Role.DEPT_MANAGER).count();
        long heads = users.stream().filter(u -> u.role() == Role.DEPT_MANAGER).count();
        long admins = users.stream().filter(u -> u.role() == Role.ADMIN).count();
        long support = users.stream().filter(u -> u.role() == Role.SUPPORT).count();
        long inactive = users.stream().filter(u -> !u.active()).count();
        tiles[0].set(String.valueOf(students), I18n.t("comptes étudiants"));
        tiles[1].set(String.valueOf(managers), I18n.f("dont {0} chefs de département", heads));
        tiles[2].set(String.valueOf(admins), I18n.f("et {0} compte(s) support", support));
        tiles[3].set(String.valueOf(inactive), inactive == 0 ? I18n.t("tous les comptes sont actifs") : I18n.t("sans accès au portail"));
        tiles[0].setSelected(ri == 1);
        tiles[1].setSelected(ri == 2);
        tiles[2].setSelected(ri == 4);
        tiles[3].setSelected(statusFilter.getSelectedIndex() == 2);
        if (statusSwitch != null) statusSwitch.setSelected(statusFilter.getSelectedIndex());
    }

    /** Students and department managers belong to a department. */
    private static boolean needsDepartment(Role r) { return r == Role.STUDENT || r == Role.DEPT_MANAGER; }

    private volatile List<Department> departmentsLoaded = new ArrayList<>();

    private static String roleName(Role r) {
        return ROLE_NAMES()[java.util.Arrays.asList(ROLES).indexOf(r)];
    }

    // =====================================================================
    // Editor (create / modify)
    // =====================================================================
    private void openEditor(UserRow u) {
        editing = u;
        formMessage.setText(" ");
        boolean self = u != null && u.id() == admin.id();
        editorTitle.setText(u == null ? I18n.t("Ajouter un utilisateur") : I18n.t("Modifier l'utilisateur"));
        nameField.setText(u == null ? "" : u.fullName());
        emailField.setText(u == null ? "" : u.email());
        roleBox.setSelectedIndex(u == null ? 0 : java.util.Arrays.asList(ROLES).indexOf(u.role()));
        deptBox.setSelectedIndex(0);
        if (u != null && u.departmentId() != null) {
            for (int i = 0; i < departments.size(); i++) if (departments.get(i).id() == u.departmentId()) deptBox.setSelectedIndex(i + 1);
        }
        activeBox.setSelectedIndex(u == null || u.active() ? 0 : 1);
        serviceBox.setSelectedIndex(-1);
        if (u != null && u.serviceId() != null) {
            for (int i = 0; i < services.size(); i++) {
                if (services.get(i).id() == u.serviceId()) serviceBox.setSelectedIndex(i);
            }
        } else if (!services.isEmpty()) {
            serviceBox.setSelectedIndex(0);
        }
        serviceBox.setEnabled(roleBox.getSelectedIndex() == 1);
        deptBox.setEnabled(needsDepartment(ROLES[roleBox.getSelectedIndex()]));
        passwordField.setText("");
        passwordLabel.setText(u == null ? I18n.t("Mot de passe *") : I18n.t("Nouveau mot de passe (optionnel)"));
        roleBox.setEnabled(!self);
        activeBox.setEnabled(!self);
        selfNote.setText(self ? I18n.t("C'est votre compte : son rôle et son statut ne peuvent pas être modifiés ici.") : " ");
        credentials.show(u != null && !self && u.role() != Role.ADMIN ? u : null);
        editor.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        editor.setVisible(true);
        revalidate();
        repaint();
    }

    private void closeEditor() {
        editor.setVisible(false);
        editing = null;
        revalidate();
        repaint();
    }

    private void save() {
        String name = nameField.getText().trim();
        String email = emailField.getText().trim().toLowerCase(I18n.locale());
        String password = new String(passwordField.getPassword());
        Role role = ROLES[roleBox.getSelectedIndex()];
        boolean active = activeBox.getSelectedIndex() == 0;
        Integer serviceId = null;
        if (role == Role.MANAGER) {
            int si = serviceBox.getSelectedIndex();
            if (si < 0 || si >= services.size()) {
                setFormMessage(I18n.t("Choisissez le service du responsable."), true);
                return;
            }
            serviceId = services.get(si).id();
        }
        Integer departmentId = null;
        if (needsDepartment(role)) {
            int di = deptBox.getSelectedIndex() - 1;
            if (di >= 0 && di < departments.size()) departmentId = departments.get(di).id();
            if (role == Role.DEPT_MANAGER && departmentId == null) {
                setFormMessage(I18n.t("Choisissez le département du responsable."), true);
                return;
            }
        }
        if (name.isEmpty()) {
            setFormMessage(I18n.t("Saisissez le nom complet."), true);
            return;
        }
        if (!EMAIL.matcher(email).matches()) {
            setFormMessage(I18n.t("Adresse e-mail invalide."), true);
            return;
        }
        boolean creating = editing == null;
        if ((creating || !password.isEmpty())
                && (password.length() < 8 || !password.matches(".*[A-Za-z].*") || !password.matches(".*\\d.*"))) {
            setFormMessage(I18n.t("Mot de passe : 8 caractères minimum, avec une lettre et un chiffre."), true);
            return;
        }

        final UserRow target = editing;
        final Integer finalServiceId = serviceId;
        final Integer finalDepartmentId = departmentId;
        saveBtn.setEnabled(false);
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws Exception {
                int exceptId = target == null ? -1 : target.id();
                if (adminDao.emailTaken(email, exceptId)) return I18n.t("Cette adresse e-mail est déjà utilisée.");
                String action;
                if (target == null) {
                    adminDao.createUser(name, email, role, finalServiceId, active, password);
                    adminDao.setUserDepartment(adminDao.idOf(email), finalDepartmentId);
                    action = I18n.t("Compte créé : ") + name + " (" + roleName(role).toLowerCase(I18n.locale()) + ")";
                } else {
                    adminDao.updateUser(target.id(), name, email, role, finalServiceId, active);
                    adminDao.setUserDepartment(target.id(), finalDepartmentId);
                    if (!password.isEmpty()) {
                        // someone else's account: they must replace it at their next sign-in; your own: it is yours
                        if (target.id() == admin.id()) new dao.UserDao().setOwnPassword(target.id(), password);
                        else adminDao.resetPassword(target.id(), password);
                    }
                    if (target.active() && !active) action = I18n.t("Compte désactivé : ") + name;
                    else if (!target.active() && active) action = I18n.t("Compte réactivé : ") + name;
                    else action = I18n.t("Compte modifié : ") + name;
                }
                try {
                    auditDao.log(admin.id(), action);
                } catch (SQLException ignored) {
                    // the audit table is optional; the account was saved anyway
                }
                return null;
            }
            @Override protected void done() {
                saveBtn.setEnabled(true);
                try {
                    String error = get();
                    if (error != null) {
                        setFormMessage(error, true);
                        return;
                    }
                    closeEditor();
                    setMessage(creating ? I18n.t("Compte créé : ") + name + "." : I18n.t("Compte enregistré : ") + name + ".", false);
                    reload();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setFormMessage(I18n.t("L'enregistrement a échoué."), true);
                }
            }
        }.execute();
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

    private void setFormMessage(String text, boolean error) {
        formMessage.setText(text);
        formMessage.setForeground(error ? RED : Theme.SUCCESS);
    }

    private void setMessage(String text, boolean error) {
        message.setText(text);
        message.setForeground(error ? RED : Theme.SUCCESS);
    }

    // =====================================================================
    // Sign-in details of a student or a manager
    // =====================================================================
    /**
     * How the person signs in: e-mail, matricule for a student, and the state of the password. The
     * password itself is never shown (only its BCrypt hash is stored, nobody can read it): the
     * administrator gives a temporary one instead, which the person must replace at the next sign-in.
     */
    private final class CredentialsPanel extends RoundedPanel {
        private final JLabel email = value(), matricule = value(), matriculeTitle = small(I18n.t("Matricule"));
        private final JLabel status = new JLabel(" ");
        private final JButton reset = Buttons.secondary(I18n.t("Réinitialiser le mot de passe"));
        private final JButton unlock = Buttons.secondary(I18n.t("Débloquer le compte"));
        private UserRow user;

        CredentialsPanel() {
            super(14, Theme.CREAM, Theme.BORDER);
            setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
            setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));
            setAlignmentX(Component.LEFT_ALIGNMENT);
            add(label(I18n.t("Identifiants de connexion"), Theme.font(Font.BOLD, 15), Theme.DARK));
            add(Box.createVerticalStrut(10));
            JPanel grid = new JPanel(new GridLayout(2, 3, 20, 2));
            grid.setOpaque(false);
            grid.setAlignmentX(Component.LEFT_ALIGNMENT);
            grid.add(small(I18n.t("E-mail")));
            grid.add(matriculeTitle);
            grid.add(small(I18n.t("Mot de passe")));
            grid.add(email);
            grid.add(matricule);
            grid.add(value(I18n.t("Chiffré · illisible, même pour l'administration")));
            grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, grid.getPreferredSize().height));
            add(grid);
            add(Box.createVerticalStrut(10));
            status.setFont(Theme.font(Font.PLAIN, 12));
            status.setAlignmentX(Component.LEFT_ALIGNMENT);
            add(status);
            add(Box.createVerticalStrut(10));
            JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            buttons.setOpaque(false);
            buttons.setAlignmentX(Component.LEFT_ALIGNMENT);
            for (JButton b : new JButton[]{reset, unlock}) b.setPreferredSize(new Dimension(b.getPreferredSize().width + 8, 38));
            buttons.add(reset);
            buttons.add(Box.createHorizontalStrut(10));
            buttons.add(unlock);
            buttons.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
            add(buttons);
            reset.addActionListener(e -> resetPassword());
            unlock.addActionListener(e -> unlock());
            setVisible(false);
        }

        /** Shows the details of this account (null hides the panel: new account, your own, or an administrator). */
        void show(UserRow u) {
            user = u;
            setVisible(u != null);
            if (u == null) return;
            boolean student = u.role() == Role.STUDENT;
            matriculeTitle.setVisible(student);
            matricule.setVisible(student);
            email.setText(u.email());
            matricule.setText("…");
            status.setText(" ");
            unlock.setVisible(false);
            load();
        }

        private void load() {
            UserRow u = user;
            new SwingWorker<AdminDao.Credentials, Void>() {
                @Override protected AdminDao.Credentials doInBackground() throws Exception { return adminDao.credentials(u.id()); }
                @Override protected void done() {
                    if (u != user) return;
                    try {
                        AdminDao.Credentials c = get();
                        if (c == null) return;
                        email.setText(c.email());
                        matricule.setText(c.studentNumber() == null ? "—" : c.studentNumber());
                        String text = u.role() == Role.STUDENT ? I18n.t("Se connecte avec son e-mail ou son matricule.")
                                                               : I18n.t("Se connecte avec son e-mail.");
                        Color color = Theme.MUTED;
                        if (c.locked()) {
                            text = I18n.f("Compte bloqué après des mots de passe erronés, jusqu'à {0}.",
                                    c.lockedUntil().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")));
                            color = Theme.ERROR;
                        } else if (c.mustChange()) {
                            text = I18n.t("Mot de passe temporaire : la personne devra en choisir un nouveau à sa prochaine connexion.");
                            color = Theme.WARNING;
                        }
                        status.setText(text);
                        status.setForeground(color);
                        unlock.setVisible(c.locked());
                        revalidate();
                    } catch (Exception ex) {
                        ex.printStackTrace();
                    }
                }
            }.execute();
        }

        private void resetPassword() {
            UserRow u = user;
            if (u == null || JOptionPane.showConfirmDialog(UsersScreen.this,
                    I18n.f("Donner un nouveau mot de passe temporaire à {0} ?\nSon mot de passe actuel ne fonctionnera plus.", u.fullName()),
                    I18n.t("Confirmation"), JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
            reset.setEnabled(false);
            new SwingWorker<String, Void>() {
                @Override protected String doInBackground() throws Exception {
                    String temp = adminDao.resetToTemporary(u.id());
                    if (temp != null) {
                        new dao.AccountEventDao().record(u.id(), dao.AccountEventDao.PASSWORD_RESET, admin.id(), null);
                        try {
                            auditDao.log(admin.id(), I18n.t("Mot de passe réinitialisé : ") + u.fullName());
                        } catch (SQLException ignored) {
                            // the audit table is optional; the password was changed anyway
                        }
                    }
                    return temp;
                }
                @Override protected void done() {
                    reset.setEnabled(true);
                    try {
                        String temp = get();
                        if (temp == null) {
                            setMessage(I18n.t("La réinitialisation a échoué."), true);
                            return;
                        }
                        showTemporary(u, temp);
                        load();
                    } catch (Exception ex) {
                        ex.printStackTrace();
                        setMessage(I18n.t("La réinitialisation a échoué."), true);
                    }
                }
            }.execute();
        }

        /** The temporary password, once, with a button to copy it. */
        private void showTemporary(UserRow u, String temp) {
            JPanel p = new JPanel();
            p.setLayout(new RtlBoxLayout(p, BoxLayout.Y_AXIS));
            p.add(label("<html><div" + I18n.htmlAlign() + " style='width:300px'>"
                    + I18n.f("Communiquez ce mot de passe temporaire à {0}. Il ne sera plus affiché : à sa prochaine connexion, la personne devra choisir le sien.", u.fullName())
                    + "</div></html>", Theme.font(Font.PLAIN, 13), Theme.DARK));
            p.add(Box.createVerticalStrut(12));
            JTextField field = new JTextField(temp);
            field.setEditable(false);
            field.setFont(new Font(Font.MONOSPACED, Font.BOLD, 20));
            field.setHorizontalAlignment(JTextField.CENTER);
            field.setAlignmentX(Component.LEFT_ALIGNMENT);
            field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
            field.setPreferredSize(new Dimension(320, 46));
            field.getAccessibleContext().setAccessibleName(I18n.t("Mot de passe temporaire"));
            p.add(field);
            p.add(Box.createVerticalStrut(8));
            JButton copy = Buttons.secondary(I18n.t("Copier"));
            copy.addActionListener(e -> {
                java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                        .setContents(new java.awt.datatransfer.StringSelection(temp), null);
                copy.setText(I18n.t("Copié"));
            });
            JPanel row = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
            row.setAlignmentX(Component.LEFT_ALIGNMENT);
            row.add(copy);
            p.add(row);
            JOptionPane.showMessageDialog(UsersScreen.this, p, I18n.t("Mot de passe temporaire"), JOptionPane.INFORMATION_MESSAGE);
            setMessage(I18n.f("Mot de passe de {0} réinitialisé.", u.fullName()), false);
        }

        private void unlock() {
            UserRow u = user;
            unlock.setEnabled(false);
            new SwingWorker<Void, Void>() {
                @Override protected Void doInBackground() throws Exception {
                    adminDao.unlock(u.id());
                    new dao.AccountEventDao().record(u.id(), dao.AccountEventDao.UNLOCKED, admin.id(), null);
                    try {
                        auditDao.log(admin.id(), I18n.t("Compte débloqué : ") + u.fullName());
                    } catch (SQLException ignored) {
                        // optional
                    }
                    return null;
                }
                @Override protected void done() {
                    unlock.setEnabled(true);
                    setMessage(I18n.f("Le compte de {0} est débloqué.", u.fullName()), false);
                    load();
                }
            }.execute();
        }

        private JLabel small(String text) { return label(text, Theme.font(Font.PLAIN, 12), Theme.MUTED); }
        private JLabel value() { return value(" "); }
        private JLabel value(String text) { return label(text, Theme.font(Font.BOLD, 13), Theme.DARK); }
    }
}
