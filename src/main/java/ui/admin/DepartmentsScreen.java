package ui.admin;

import dao.TranslationDao;
import model.Translations;
import dao.AdminDao;
import dao.AuditDao;
import dao.DepartmentDao;
import model.Department;
import model.Service;
import model.User;
import ui.common.AccountPage;
import ui.common.Buttons;
import ui.common.FitPanel;
import ui.common.I18n;
import ui.common.PageHeader;
import ui.common.RoundedPanel;
import ui.common.RtlBoxLayout;
import ui.common.ServiceIcon;
import ui.common.StatusChip;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Administrator screen "Départements": the academic departments (Informatique, Génie civil...). Each
 * card shows its services, students and department managers. "+ Nouveau département" and "Modifier"
 * open an editor in the page: name, description, active, and which services belong to it (a service
 * belongs to one department at most; the others are university-wide, open to every student).
 * Department managers and students get their department in "Utilisateurs". Changes go to the audit log.
 */
public class DepartmentsScreen extends JPanel {
    private final User admin;
    private final DepartmentDao dao = new DepartmentDao();
    private final AdminDao adminDao = new AdminDao();
    private final AuditDao audit = new AuditDao();

    private List<DepartmentDao.Summary> departments = List.of();
    private List<Service> services = List.of();
    private Map<Integer, Integer> serviceDept = new HashMap<>();

    private final JPanel cards = new FitPanel(new GridLayout(0, 2, 16, 16));
    private final JLabel message = AccountPage.message();

    // editor
    private final RoundedPanel editor = new RoundedPanel(16, Theme.SURFACE, Theme.ACCENT);
    private final JLabel editorTitle = AccountPage.label(" ", Theme.font(Font.BOLD, 18), Theme.DARK);
    private final JTextField name = new JTextField();
    private final JTextField description = new JTextField();
    private final TranslationFields translations = new TranslationFields(false);
    private final JCheckBox active = AccountPage.check(I18n.t("Département actif"));
    private final JPanel serviceChecks = new FitPanel(new GridLayout(0, 2, 12, 6));
    private final Map<Integer, JCheckBox> checks = new HashMap<>();
    private final JLabel editorMsg = AccountPage.message();
    private final JButton save = Buttons.primary(I18n.t("Enregistrer"));
    private Department editing;                                   // null while creating

    public DepartmentsScreen(User admin) {
        this.admin = admin;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 28, 40));

        JPanel head = new JPanel(new BorderLayout(20, 0));
        head.setOpaque(false);
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.add(new PageHeader(I18n.t("Administration / Départements"), I18n.t("Départements"),
                I18n.t("Les départements académiques, leurs services et leurs étudiants.")), BorderLayout.CENTER);
        JButton create = Buttons.primary(I18n.t("+ Nouveau département"));
        create.setPreferredSize(new Dimension(create.getPreferredSize().width + 8, 42));
        create.addActionListener(e -> openEditor(null));
        JPanel end = new JPanel(new java.awt.GridBagLayout());
        end.setOpaque(false);
        end.add(create);
        head.add(end, BorderLayout.LINE_END);
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, head.getPreferredSize().height));
        add(head);
        add(Box.createVerticalStrut(18));
        add(buildEditor());
        add(Box.createVerticalStrut(6));
        add(message);
        add(Box.createVerticalStrut(10));
        cards.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(cards);
        add(Box.createVerticalStrut(14));
        add(AccountPage.note(I18n.t("Un service sans département est commun à toute l'université : tous les étudiants peuvent l'utiliser. Le département des étudiants et des responsables de département se règle dans « Utilisateurs ».")));
        add(Box.createVerticalGlue());
        reload();
    }

    // =====================================================================
    // Cards
    // =====================================================================
    private void fill() {
        cards.removeAll();
        if (departments.isEmpty()) {
            cards.add(AccountPage.label(I18n.t("Aucun département pour le moment. Créez le premier avec « + Nouveau département »."),
                    Theme.font(Font.PLAIN, 14), Theme.MUTED));
        }
        for (DepartmentDao.Summary s : departments) cards.add(card(s));
        cards.revalidate();
        cards.repaint();
    }

    private JComponent card(DepartmentDao.Summary s) {
        Department d = s.department();
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new RtlBoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(18, 20, 18, 20));

        JPanel head = new JPanel(new BorderLayout(10, 0));
        head.setOpaque(false);
        head.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.add(AccountPage.label(I18n.data(d.name()), Theme.font(Font.BOLD, 17), Theme.DARK), BorderLayout.CENTER);
        if (!d.active()) {
            JPanel chip = new JPanel(new java.awt.GridBagLayout());
            chip.setOpaque(false);
            chip.add(new StatusChip(I18n.t("Inactif"), Theme.ERROR_BG, Theme.ERROR));
            head.add(chip, BorderLayout.LINE_END);
        }
        head.setMaximumSize(new Dimension(Integer.MAX_VALUE, head.getPreferredSize().height));
        card.add(head);
        if (d.description() != null) {
            card.add(Box.createVerticalStrut(2));
            card.add(AccountPage.label(I18n.data(d.description()), Theme.font(Font.PLAIN, 12), Theme.MUTED));
        }
        card.add(Box.createVerticalStrut(12));

        JPanel figures = new JPanel(new GridLayout(1, 2, 12, 0));
        figures.setOpaque(false);
        figures.setAlignmentX(Component.LEFT_ALIGNMENT);
        figures.add(figure(I18n.t("Services"), String.valueOf(s.services())));
        figures.add(figure(I18n.t("Étudiants"), String.valueOf(s.students())));
        figures.setMaximumSize(new Dimension(Integer.MAX_VALUE, figures.getPreferredSize().height));
        card.add(figures);
        card.add(Box.createVerticalStrut(10));

        // its services, with their icon
        JPanel list = new ui.common.WrapPanel(0, 4);             // a long list goes on to a second line
        list.setOpaque(false);
        list.setAlignmentX(Component.LEFT_ALIGNMENT);
        int n = 0;
        for (Service svc : services) {
            if (!Integer.valueOf(d.id()).equals(serviceDept.get(svc.id()))) continue;
            JLabel l = new JLabel(I18n.data(svc.name()), ServiceIcon.of(svc, 16, null), JLabel.LEADING);
            l.setFont(Theme.font(Font.PLAIN, 12));
            l.setForeground(Theme.DARK);
            l.setIconTextGap(6);
            l.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 14));
            list.add(l);
            n++;
        }
        if (n == 0) list.add(AccountPage.label(I18n.t("Aucun service : ajoutez-en avec « Modifier »."), Theme.font(Font.PLAIN, 12), Theme.WARNING));
        card.add(list);
        card.add(Box.createVerticalStrut(6));
        card.add(AccountPage.label(s.managers() == null ? I18n.t("Aucun responsable de département")
                        : I18n.f("Responsable : {0}", s.managers()), Theme.font(Font.PLAIN, 12),
                s.managers() == null ? Theme.WARNING : Theme.MUTED));
        card.add(Box.createVerticalStrut(12));
        card.add(Box.createVerticalGlue());
        JButton edit = Buttons.secondary(I18n.t("Modifier"));
        edit.setAlignmentX(Component.LEFT_ALIGNMENT);
        edit.setPreferredSize(new Dimension(edit.getPreferredSize().width + 16, 36));
        edit.setMaximumSize(edit.getPreferredSize());
        edit.getAccessibleContext().setAccessibleName(I18n.f("Modifier le département {0}", d.name()));
        edit.addActionListener(e -> openEditor(d));
        card.add(edit);
        return card;
    }

    private static JComponent figure(String title, String value) {
        RoundedPanel t = new RoundedPanel(10, Theme.SOFT, null);
        t.setLayout(new RtlBoxLayout(t, BoxLayout.Y_AXIS));
        t.setBorder(BorderFactory.createEmptyBorder(8, 12, 8, 12));
        t.add(AccountPage.label(title, Theme.font(Font.PLAIN, 11), Theme.MUTED));
        t.add(AccountPage.label(value, Theme.font(Font.BOLD, 18), Theme.DARK));
        return t;
    }

    // =====================================================================
    // Editor
    // =====================================================================
    private JComponent buildEditor() {
        editor.setLayout(new RtlBoxLayout(editor, BoxLayout.Y_AXIS));
        editor.setBorder(BorderFactory.createEmptyBorder(20, 24, 18, 24));
        editor.setAlignmentX(Component.LEFT_ALIGNMENT);
        editor.add(editorTitle);
        editor.add(Box.createVerticalStrut(14));
        editor.add(AccountPage.twoColumns(AccountPage.field(I18n.t("Nom *"), name, I18n.t("Ex. Département d'informatique")),
                AccountPage.field(I18n.t("Description"), description, I18n.t("Ex. Faculté des mathématiques et de l'informatique"))));
        editor.add(Box.createVerticalStrut(16));
        editor.add(AccountPage.label(I18n.t("Traductions (facultatif)"), Theme.font(Font.BOLD, 13), Theme.DARK));
        editor.add(Box.createVerticalStrut(4));
        editor.add(translations);
        editor.add(Box.createVerticalStrut(10));
        editor.add(active);
        editor.add(Box.createVerticalStrut(14));
        editor.add(AccountPage.label(I18n.t("Services du département"), Theme.font(Font.BOLD, 13), Theme.DARK));
        editor.add(Box.createVerticalStrut(2));
        editor.add(AccountPage.note(I18n.t("Cochez les services qui appartiennent à ce département. Un service déjà dans un autre département y est déplacé.")));
        editor.add(Box.createVerticalStrut(8));
        serviceChecks.setAlignmentX(Component.LEFT_ALIGNMENT);
        editor.add(serviceChecks);
        editor.add(Box.createVerticalStrut(14));
        JButton cancel = Buttons.secondary(I18n.t("Annuler"));
        cancel.addActionListener(e -> closeEditor());
        save.addActionListener(e -> save());
        JPanel row = AccountPage.actions(editorMsg, save);
        JPanel endButtons = (JPanel) ((BorderLayout) row.getLayout()).getLayoutComponent(BorderLayout.LINE_END);
        cancel.setPreferredSize(new Dimension(cancel.getPreferredSize().width + 8, 42));
        endButtons.add(cancel, 0);
        endButtons.add(Box.createHorizontalStrut(10), 1);
        editor.add(row);
        editor.setVisible(false);
        return editor;
    }

    private void openEditor(Department d) {
        editing = d;
        editorTitle.setText(d == null ? I18n.t("Nouveau département") : I18n.f("Modifier « {0} »", I18n.data(d.name())));
        name.setText(d == null ? "" : d.name());
        description.setText(d == null || d.description() == null ? "" : d.description());
        active.setSelected(d == null || d.active());
        active.setVisible(d != null);
        translations.set(Translations.NONE);
        if (d != null) {
            new SwingWorker<Translations, Void>() {
                @Override protected Translations doInBackground() throws Exception { return new TranslationDao().forDepartment(d.id()); }
                @Override protected void done() {
                    try {
                        if (editing == d) translations.set(get());
                    } catch (Exception ex) {
                        System.err.println("Translations not loaded: " + ex.getMessage());
                    }
                }
            }.execute();
        }
        serviceChecks.removeAll();
        checks.clear();
        Map<Integer, String> deptNames = new HashMap<>();
        for (DepartmentDao.Summary s : departments) deptNames.put(s.department().id(), s.department().name());
        for (Service svc : services) {
            Integer in = serviceDept.get(svc.id());
            boolean mine = d != null && Integer.valueOf(d.id()).equals(in);
            String text = I18n.data(svc.name()) + (in != null && !mine ? "  ·  " + I18n.data(deptNames.getOrDefault(in, "")) : "")
                    + (svc.active() ? "" : I18n.t(" (inactif)"));
            JCheckBox c = AccountPage.check(text);
            c.setFont(Theme.font(Font.PLAIN, 13));
            c.setIcon(null);
            c.setSelected(mine);
            checks.put(svc.id(), c);
            serviceChecks.add(c);
        }
        editorMsg.setText(" ");
        editor.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        editor.setVisible(true);
        revalidate();
        repaint();
        name.requestFocusInWindow();
    }

    private void closeEditor() {
        editor.setVisible(false);
        editing = null;
        revalidate();
        repaint();
    }

    private void save() {
        String n = name.getText().strip(), desc = description.getText().strip();
        if (n.length() < 3 || n.length() > 100) {
            AccountPage.setMessage(editorMsg, I18n.t("Le nom doit contenir entre 3 et 100 caractères."), true);
            return;
        }
        if (desc.length() > 255) {
            AccountPage.setMessage(editorMsg, I18n.t("Description trop longue (255 caractères au maximum)."), true);
            return;
        }
        String translationProblem = translations.problem();
        if (translationProblem != null) {
            AccountPage.setMessage(editorMsg, translationProblem, true);
            return;
        }
        Translations typed = translations.get();
        Department d = editing;
        boolean act = active.isSelected();
        List<Integer> chosen = new ArrayList<>(), removed = new ArrayList<>();
        for (Map.Entry<Integer, JCheckBox> e : checks.entrySet()) {
            boolean wasMine = d != null && Integer.valueOf(d.id()).equals(serviceDept.get(e.getKey()));
            if (e.getValue().isSelected()) chosen.add(e.getKey());
            else if (wasMine) removed.add(e.getKey());
        }
        save.setEnabled(false);
        new SwingWorker<String, Void>() {
            @Override protected String doInBackground() throws Exception {
                if (dao.nameTaken(n, d == null ? -1 : d.id())) return I18n.t("Un département porte déjà ce nom.");
                int id;
                if (d == null) {
                    dao.create(n, desc);
                    id = dao.all().stream().filter(x -> x.name().equalsIgnoreCase(n)).findFirst().orElseThrow().id();
                } else {
                    dao.update(d.id(), n, desc, act);
                    id = d.id();
                }
                for (int s : chosen) dao.setServiceDepartment(s, id);
                for (int s : removed) dao.setServiceDepartment(s, null);         // back to university-wide
                try {
                    new TranslationDao().saveDepartment(n, typed);
                    I18n.reloadDataTexts();                     // every screen shows the new names at once
                } catch (java.sql.SQLException ex) {
                    System.err.println("Translations not saved (run database/translations.sql): " + ex.getMessage());
                }
                try {
                    audit.log(admin.id(), (d == null ? "Département créé : " : "Département modifié : ") + n
                            + " (" + chosen.size() + " service(s))");
                } catch (Exception ignored) {
                    // optional
                }
                return null;
            }
            @Override protected void done() {
                save.setEnabled(true);
                try {
                    String err = get();
                    if (err != null) {
                        AccountPage.setMessage(editorMsg, err, true);
                        return;
                    }
                    closeEditor();
                    AccountPage.setMessage(message, d == null ? I18n.f("Département « {0} » créé.", n) : I18n.t("Département enregistré."), false);
                    reload();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    AccountPage.setMessage(editorMsg, I18n.t("L'enregistrement a échoué."), true);
                }
            }
        }.execute();
    }

    // =====================================================================
    // Data
    // =====================================================================
    private void reload() {
        new SwingWorker<Object[], Void>() {
            @Override protected Object[] doInBackground() throws Exception {
                return new Object[]{dao.summaries(), adminDao.allServices(), dao.serviceDepartments()};
            }
            @Override @SuppressWarnings("unchecked") protected void done() {
                try {
                    Object[] r = get();
                    departments = (List<DepartmentDao.Summary>) r[0];
                    services = (List<Service>) r[1];
                    serviceDept = (Map<Integer, Integer>) r[2];
                    fill();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    AccountPage.setMessage(message, I18n.t("Impossible de charger les départements."), true);
                }
            }
        }.execute();
    }
}
