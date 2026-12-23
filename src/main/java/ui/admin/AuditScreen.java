package ui.admin;

import ui.common.ApptParts;
import javax.swing.JComponent;
import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.AuditDao;
import dao.AuditDao.AuditEntry;
import ui.common.Buttons;
import ui.common.RoundedPanel;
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
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Insets;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** Administrator screen "Journal d'audit": every recorded operation, with search and paging. */
public class AuditScreen extends JPanel {
    private static final Color RED = Theme.ERROR;
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static String[] COLUMNS() { return new String[]{I18n.t("Date et heure"), I18n.t("Utilisateur"), I18n.t("Action")}; }   // translated each time (language can change)
    private static final int PAGE_SIZE = 15;

    private record Result(int total, int page, List<AuditEntry> entries) {}

    private final AuditDao dao = new AuditDao();
    private int page;
    private int total;
    private int ticket;      // ignores the answer of an older request

    private final JTextField search = new JTextField();
    private final Timer debounce = new Timer(300, e -> {
        page = 0;
        load();
    });
    private final DefaultTableModel model = new DefaultTableModel(COLUMNS(), 0) {
        @Override public boolean isCellEditable(int r, int c) { return false; }
    };
    private final JTable table = new JTable(model);
    private final JButton prev = Buttons.secondary(I18n.t("Précédent"));
    private final JButton next = Buttons.secondary(I18n.t("Suivant"));
    private final JLabel pageLabel = new JLabel(" ");
    private final JLabel countLabel = new JLabel(" ");
    private final JLabel message = new JLabel(" ");
    private RoundedPanel tableCard;
    private final RoundedPanel timeline = new RoundedPanel(18, Theme.SURFACE, Theme.BORDER);

    public AuditScreen() {
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));
        debounce.setRepeats(false);

        add(label(I18n.t("Journal d'audit"), Theme.font(Font.BOLD, 32), Theme.DARK));   // large title, as on every page (no breadcrumb)
        add(Box.createVerticalStrut(14));
        add(label(I18n.t("Historique des opérations effectuées dans l'espace d'administration."),
                Theme.font(Font.PLAIN, 15), Theme.MUTED));
        add(Box.createVerticalStrut(20));
        add(buildSearchCard());
        add(Box.createVerticalStrut(10));
        add(chips());
        add(Box.createVerticalStrut(16));
        timeline.setLayout(new RtlBoxLayout(timeline, BoxLayout.Y_AXIS));
        timeline.setBorder(BorderFactory.createEmptyBorder(8, 22, 12, 22));
        timeline.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(timeline);
        add(Box.createVerticalStrut(10));
        add(buildPager());

        message.setFont(Theme.font(Font.PLAIN, 13));
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(message);

        load();
    }

    // =====================================================================
    // Layout
    // =====================================================================
    private RoundedPanel buildSearchCard() {
        RoundedPanel card = new RoundedPanel(16, Theme.SURFACE, null);
        card.setOpaque(false);
        card.setFill(new Color(0, 0, 0, 0));
        card.setLayout(new BorderLayout(14, 0));
        card.setAlignmentX(Component.LEFT_ALIGNMENT);

        search.putClientProperty("JTextField.showClearButton", true);
        search.getAccessibleContext().setAccessibleName(I18n.t("Recherche par utilisateur ou par action"));
        search.setFont(Theme.BODY);
        search.putClientProperty("JTextField.placeholderText", I18n.t("Recherche par utilisateur ou par action"));
        search.putClientProperty("JTextField.padding", new Insets(0, 14, 0, 14));
        search.setPreferredSize(new Dimension(100, 42));
        card.add(search, BorderLayout.CENTER);

        JButton reset = Buttons.secondary(I18n.t("Réinitialiser"));
        reset.setPreferredSize(new Dimension(reset.getPreferredSize().width, 42));
        reset.addActionListener(e -> search.setText(""));
        card.add(reset, BorderLayout.LINE_END);

        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e)  { debounce.restart(); }
            @Override public void removeUpdate(DocumentEvent e)  { debounce.restart(); }
            @Override public void changedUpdate(DocumentEvent e) { debounce.restart(); }
        });

        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
        return card;
    }

    /** Words that often come back in the journal: one click puts it in the search box (a second click clears it). */
    private JComponent chips() {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEADING, 8, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(label(I18n.t("Filtres rapides :"), Theme.font(Font.PLAIN, 13), Theme.MUTED));
        // the journal is written in French: the chip shows the translated word but searches the French one
        for (String word : new String[]{"Mot de passe", "Service", "Département", "Support", "Jour férié"}) {
            JButton chip = new JButton(I18n.t(word));
            chip.setFont(Theme.font(Font.BOLD, 12));
            chip.setFocusPainted(false);
            chip.putClientProperty("FlatLaf.style", "arc: 999; borderWidth: 1; focusWidth: 0; borderColor: " + hex(Theme.BORDER)
                    + "; background: " + hex(Theme.SURFACE) + "; hoverBackground: " + hex(Theme.HOVER));
            chip.setForeground(Theme.DARK);
            chip.setPreferredSize(new Dimension(chip.getPreferredSize().width, 30));
            chip.addActionListener(e -> search.setText(search.getText().strip().equalsIgnoreCase(word) ? "" : word));
            row.add(chip);
        }
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        return row;
    }

    private static String hex(Color c) { return String.format("#%06X", c.getRGB() & 0xFFFFFF); }

    /** One journal line: a coloured mark for the kind of change, what was done, who, and when. */
    private static JComponent entry(AuditEntry e, boolean last) {
        String a = e.action().toLowerCase(java.util.Locale.ROOT);
        Color c;
        int glyph;
        if (a.contains("supprim") || a.contains("désactiv") || a.contains("bloqu")) { c = Theme.ERROR; glyph = ApptParts.Glyph.TAG; }
        else if (a.contains("mot de passe") || a.contains("support") || a.contains("session")) { c = Theme.WARNING; glyph = ApptParts.Glyph.CLOCK; }
        else if (a.contains("créé") || a.contains("ajout") || a.contains("affect")) { c = Theme.SUCCESS; glyph = ApptParts.Glyph.CHECK; }
        else if (a.contains("modifi") || a.contains("changé") || a.contains("mis à jour")) { c = Theme.PRIMARY; glyph = ApptParts.Glyph.DOC; }
        else { c = Theme.MUTED; glyph = ApptParts.Glyph.BULB; }
        JPanel row = new JPanel(new BorderLayout(14, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setBorder(BorderFactory.createCompoundBorder(
                last ? BorderFactory.createEmptyBorder() : BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER),
                BorderFactory.createEmptyBorder(12, 0, 12, 0)));
        ApptParts.Glyph icon = new ApptParts.Glyph(glyph);
        icon.color = c;
        JLabel badge = new JLabel(icon) {
            @Override protected void paintComponent(java.awt.Graphics g) {
                java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
                g2.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), Theme.isDark() ? 60 : 28));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        badge.setHorizontalAlignment(JLabel.CENTER);
        badge.setPreferredSize(new Dimension(34, 34));
        JPanel badgeBox = new JPanel(new BorderLayout());
        badgeBox.setOpaque(false);
        badgeBox.add(badge, BorderLayout.NORTH);
        row.add(badgeBox, BorderLayout.LINE_START);
        JPanel words = new JPanel();
        words.setOpaque(false);
        words.setLayout(new RtlBoxLayout(words, BoxLayout.Y_AXIS));
        words.add(ApptParts.para(e.action(), Theme.font(Font.BOLD, 14), Theme.DARK, 720));
        words.add(Box.createVerticalStrut(4));
        JPanel who = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        who.setOpaque(false);
        who.setAlignmentX(Component.LEFT_ALIGNMENT);
        who.add(new ui.common.AvatarView(0, e.userName() == null ? "?" : e.userName(), 20));
        who.add(Box.createHorizontalStrut(6));
        who.add(label(e.userName() == null ? I18n.t("Système") : e.userName(), Theme.font(Font.PLAIN, 12), Theme.MUTED));
        words.add(who);
        row.add(words, BorderLayout.CENTER);
        JLabel time = label(e.when().format(DateTimeFormatter.ofPattern("HH:mm")), Theme.font(Font.BOLD, 12), Theme.MUTED);
        JPanel timeBox = new JPanel(new BorderLayout());
        timeBox.setOpaque(false);
        timeBox.add(time, BorderLayout.NORTH);
        row.add(timeBox, BorderLayout.LINE_END);
        row.getAccessibleContext().setAccessibleName(e.when().format(WHEN) + ", " + e.userName() + " : " + e.action());
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private RoundedPanel buildTableCard() {
        TableStyle.apply(table);
        table.getAccessibleContext().setAccessibleName(I18n.t("Journal d'audit : date, utilisateur et action"));
        table.getColumnModel().getColumn(0).setCellRenderer(new TableStyle.TextCell(false));
        table.getColumnModel().getColumn(1).setCellRenderer(new TableStyle.TextCell(true));
        table.getColumnModel().getColumn(2).setCellRenderer(new TableStyle.TextCell(false));
        int[] widths = {170, 200, 560};
        for (int i = 0; i < widths.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        tableCard = TableStyle.card(table);
        setTableHeight(0);
        return tableCard;
    }

    private void setTableHeight(int rows) {
        int h = Math.max(160, 44 + 16 + 53 * rows);
        tableCard.setPreferredSize(new Dimension(100, h));
        tableCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
    }

    private JPanel buildPager() {
        countLabel.setFont(Theme.font(Font.PLAIN, 12));
        countLabel.setForeground(Theme.MUTED);
        pageLabel.setFont(Theme.font(Font.PLAIN, 13));
        pageLabel.setForeground(Theme.DARK);
        pageLabel.setHorizontalAlignment(SwingConstants.CENTER);
        pageLabel.setPreferredSize(new Dimension(120, 36));

        prev.setPreferredSize(new Dimension(prev.getPreferredSize().width, 38));
        next.setPreferredSize(new Dimension(next.getPreferredSize().width, 38));
        prev.addActionListener(e -> {
            if (page > 0) {
                page--;
                load();
            }
        });
        next.addActionListener(e -> {
            page++;
            load();
        });

        JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
        right.setOpaque(false);
        right.add(prev);
        right.add(pageLabel);
        right.add(next);

        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(countLabel, BorderLayout.LINE_START);
        row.add(right, BorderLayout.LINE_END);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        return row;
    }

    // =====================================================================
    // Data
    // =====================================================================
    private void load() {
        final int mine = ++ticket;
        final String query = search.getText().trim();
        final int wanted = page;
        new SwingWorker<Result, Void>() {
            @Override protected Result doInBackground() throws Exception {
                int count = dao.count(query);
                int pages = Math.max(1, (count + PAGE_SIZE - 1) / PAGE_SIZE);
                int p = Math.max(0, Math.min(wanted, pages - 1));
                return new Result(count, p, dao.search(query, PAGE_SIZE, p * PAGE_SIZE));
            }
            @Override protected void done() {
                if (mine != ticket) return;     // a newer request is on its way
                try {
                    Result r = get();
                    page = r.page();
                    total = r.total();
                    fill(r.entries());
                    message.setText(" ");
                } catch (Exception ex) {
                    ex.printStackTrace();
                    message.setText(I18n.t("Impossible de charger le journal d'audit."));
                    message.setForeground(RED);
                }
            }
        }.execute();
    }

    private void fill(List<AuditEntry> entries) {
        model.setRowCount(0);
        for (AuditEntry e : entries) {
            model.addRow(new Object[]{e.when().format(WHEN), e.userName(), e.action()});
        }
        // the timeline: entries grouped by day
        timeline.removeAll();
        java.time.LocalDate day = null;
        for (int i = 0; i < entries.size(); i++) {
            AuditEntry e = entries.get(i);
            java.time.LocalDate d = e.when().toLocalDate();
            if (!d.equals(day)) {
                day = d;
                timeline.add(Box.createVerticalStrut(i == 0 ? 8 : 16));
                String head = d.equals(java.time.LocalDate.now()) ? I18n.t("Aujourd'hui")
                        : d.equals(java.time.LocalDate.now().minusDays(1)) ? I18n.t("Hier")
                        : d.format(I18n.date("EEEE d MMMM yyyy"));
                head = head.isEmpty() ? head : head.substring(0, 1).toUpperCase(I18n.locale()) + head.substring(1);
                timeline.add(label(head.toUpperCase(I18n.locale()), Theme.font(Font.BOLD, 11), Theme.MUTED));
                timeline.add(Box.createVerticalStrut(2));
            }
            boolean last = i == entries.size() - 1 || !entries.get(i + 1).when().toLocalDate().equals(d);
            timeline.add(entry(e, last));
        }
        if (entries.isEmpty()) {
            timeline.add(Box.createVerticalStrut(18));
            timeline.add(label(search.getText().isBlank() ? I18n.t("Aucune opération enregistrée.") : I18n.t("Aucune opération ne correspond."),
                    Theme.font(Font.PLAIN, 14), Theme.MUTED));
            timeline.add(Box.createVerticalStrut(18));
        }
        timeline.setMaximumSize(new Dimension(Integer.MAX_VALUE, timeline.getPreferredSize().height));
        int pages = Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
        pageLabel.setText(I18n.t("Page ") + (page + 1) + I18n.t(" sur ") + pages);
        prev.setEnabled(page > 0);
        next.setEnabled(page + 1 < pages);
        countLabel.setText(total + (total > 1 ? I18n.t(" entrées") : I18n.t(" entrée")));
        revalidate();
        repaint();
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }
}