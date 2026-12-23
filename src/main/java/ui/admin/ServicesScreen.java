package ui.admin;

import ui.common.DashTile;
import ui.common.ApptParts;
import ui.common.Segmented;
import ui.common.ProgressBar;
import ui.common.AvatarView;
import ui.common.Feedback;
import javax.swing.JTextField;
import ui.common.RtlBoxLayout;
import ui.common.I18n;
import dao.AdminDao;
import dao.AdminDao.ServiceCard;
import model.Service;
import model.User;
import ui.common.Buttons;
import ui.common.RoundedPanel;
import ui.common.ServiceIcon;
import ui.common.StatusChip;
import ui.common.Theme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Administrator screen "Gestion des services": one card per service with its icon.
 * "+ Nouveau service" and "Gérer" open the full editor page (ServiceEditorScreen).
 */
public class ServicesScreen extends JPanel {
    private static final Color RED = Theme.ERROR;

    private final User admin;
    private final AdminDao adminDao = new AdminDao();

    private List<ServiceCard> cards = List.of();
    private java.util.Map<Integer, AdminDao.ServiceOverview> today = java.util.Map.of();   // today's bookings per service
    private final JPanel grid = new JPanel(new GridLayout(0, 2, 20, 20));
    private final DashTile[] tiles = new DashTile[4];
    private final JTextField search = new JTextField();
    private final JLabel count = new JLabel(" ");
    private int filter;                                  // 0 all, 1 open, 2 closed, 3 without manager
    private Segmented filters;

    private final JLabel message = new JLabel(" ");

    private final Consumer<Service> openEditor;

    /**
     * @param openEditor opens the "Nouveau service" page (null) or the edit page of a service
     * @param flash      a confirmation to show at once (after saving in the editor), or null
     */
    public ServicesScreen(User admin, Consumer<Service> openEditor, String flash) {
        this.admin = admin;
        this.openEditor = openEditor;
        setOpaque(false);
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(32, 40, 24, 40));

        add(label(I18n.t("Gestion des services"), Theme.font(Font.BOLD, 32), Theme.DARK));   // large title, as on every page (no breadcrumb)
        add(Box.createVerticalStrut(14));
        add(subtitleRow());
        add(Box.createVerticalStrut(20));
        add(tilesRow());
        add(Box.createVerticalStrut(18));
        add(toolbar());
        add(Box.createVerticalStrut(8));
        message.setFont(Theme.font(Font.PLAIN, 13));           // confirmations at the top, where they are seen
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(message);
        add(Box.createVerticalStrut(12));

        grid.setOpaque(false);
        grid.setAlignmentX(Component.LEFT_ALIGNMENT);
        add(grid);

        if (flash != null) setMessage(flash, false);

        reload();
    }

    // =====================================================================
    // Layout
    // =====================================================================
    private JPanel subtitleRow() {
        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(label(I18n.t("Administration des services universitaires."), Theme.font(Font.PLAIN, 15), Theme.MUTED),
                BorderLayout.LINE_START);
        JButton add = Buttons.primary(I18n.t("+ Nouveau service"));
        add.setPreferredSize(new Dimension(add.getPreferredSize().width, 42));
        add.addActionListener(e -> openEditor.accept(null));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 0, 0));
        right.setOpaque(false);
        right.add(add);
        row.add(right, BorderLayout.LINE_END);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        return row;
    }




    private JPanel tilesRow() {
        JPanel row = new JPanel(new GridLayout(1, 4, 16, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        tiles[0] = new DashTile(ApptParts.Glyph.PIN, Theme.PRIMARY, I18n.t("Services"), () -> setFilter(0));
        tiles[1] = new DashTile(ApptParts.Glyph.CHECK, Theme.SUCCESS, I18n.t("Ouverts"), () -> setFilter(1));
        tiles[2] = new DashTile(ApptParts.Glyph.PERSON, Theme.WARNING, I18n.t("Sans responsable"), () -> setFilter(3));
        tiles[3] = new DashTile(ApptParts.Glyph.CAL, Theme.ACCENT, I18n.t("Aujourd'hui"), null);
        for (DashTile t : tiles) row.add(t);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, row.getPreferredSize().height));
        return row;
    }

    private JPanel toolbar() {
        JPanel bar = new JPanel(new BorderLayout(12, 0));
        bar.setOpaque(false);
        bar.setAlignmentX(Component.LEFT_ALIGNMENT);
        search.putClientProperty("JTextField.placeholderText", I18n.t("Rechercher un service…"));
        search.putClientProperty("JTextField.showClearButton", true);
        search.setPreferredSize(new Dimension(280, 40));
        search.getAccessibleContext().setAccessibleName(I18n.t("Rechercher un service…"));
        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override public void insertUpdate(javax.swing.event.DocumentEvent e) { rebuildGrid(); }
            @Override public void removeUpdate(javax.swing.event.DocumentEvent e) { rebuildGrid(); }
            @Override public void changedUpdate(javax.swing.event.DocumentEvent e) { rebuildGrid(); }
        });
        filters = new Segmented(new String[]{I18n.t("Tous"), I18n.t("Ouverts"), I18n.t("Fermés"), I18n.t("Sans responsable")},
                0, this::setFilter);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        left.setOpaque(false);
        left.add(search);
        left.add(Box.createHorizontalStrut(12));
        left.add(filters);
        bar.add(left, BorderLayout.LINE_START);
        count.setFont(Theme.font(Font.PLAIN, 13));
        count.setForeground(Theme.MUTED);
        bar.add(count, BorderLayout.LINE_END);
        bar.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        return bar;
    }

    private void setFilter(int f) {
        filter = f;
        if (filters != null) filters.setSelected(f);
        rebuildGrid();
    }

    /** The service's icon on a rounded tile (the icon the admin chose, or guessed from the name). */
    private static JComponent iconTile(Service s) {
        final ServiceIcon icon = ServiceIcon.of(s, 24, null);
        JComponent tile = new JComponent() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(s.active() ? Theme.PEACH : Theme.NEUTRAL_BG);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                icon.paintIcon(this, g2, (getWidth() - 24) / 2, (getHeight() - 24) / 2);
                g2.dispose();
            }
        };
        Dimension d = new Dimension(46, 46);
        tile.setPreferredSize(d);
        tile.setMinimumSize(d);
        tile.setMaximumSize(d);
        return tile;
    }

    private RoundedPanel serviceCard(int number, ServiceCard c) {
        Service s = c.service();
        RoundedPanel card = new RoundedPanel(18, Theme.SURFACE, Theme.BORDER);
        card.setLayout(new BorderLayout(0, 14));
        card.setBorder(BorderFactory.createEmptyBorder(20, 22, 18, 22));
        card.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseEntered(java.awt.event.MouseEvent e) { card.setBorderColor(Theme.ACCENT); }
            @Override public void mouseExited(java.awt.event.MouseEvent e) {
                if (card.getMousePosition(true) == null) card.setBorderColor(Theme.BORDER);
            }
        });

        // icon, name, open or closed
        JPanel top = new JPanel(new BorderLayout(14, 0));
        top.setOpaque(false);
        top.add(iconTile(s), BorderLayout.LINE_START);
        JPanel names = new JPanel();
        names.setOpaque(false);
        names.setLayout(new RtlBoxLayout(names, BoxLayout.Y_AXIS));
        String name = I18n.data(s.name());
        names.add(ApptParts.para(name, Theme.font(Font.BOLD, 17), Theme.DARK, 340));   // long names wrap, never clipped
        names.add(Box.createVerticalStrut(4));
        JPanel pills = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        pills.setOpaque(false);
        pills.setAlignmentX(Component.LEFT_ALIGNMENT);
        pills.add(new ApptParts.Pill(s.active() ? I18n.t("Ouvert") : I18n.t("Fermé"), s.active() ? Theme.SUCCESS : Theme.MUTED));
        pills.add(Box.createHorizontalStrut(12));
        pills.add(label(I18n.f("{0} min par rendez-vous", s.durationMin()), Theme.font(Font.PLAIN, 12), Theme.MUTED));
        names.add(pills);
        top.add(names, BorderLayout.CENTER);
        card.add(top, BorderLayout.NORTH);

        // what it does, where, and today
        JPanel mid = new JPanel();
        mid.setOpaque(false);
        mid.setLayout(new RtlBoxLayout(mid, BoxLayout.Y_AXIS));
        String desc = s.description() == null || s.description().isBlank() ? I18n.t("Pas de description.") : I18n.data(s.description());
        if (desc.length() > 120) desc = desc.substring(0, 117) + "…";
        mid.add(ApptParts.para(desc, Theme.font(Font.PLAIN, 13), Theme.DARK, 420));
        if (s.location() != null && !s.location().isBlank()) {
            mid.add(Box.createVerticalStrut(6));
            ApptParts.Glyph pin = new ApptParts.Glyph(ApptParts.Glyph.PIN);
            pin.color = Theme.MUTED;
            String loc = s.location().length() > 60 ? s.location().substring(0, 59) + "…" : s.location();
            JLabel where = label(loc, Theme.font(Font.PLAIN, 12), Theme.MUTED);
            where.setIcon(pin);
            where.setIconTextGap(6);
            where.setToolTipText(s.location());
            mid.add(where);
        }
        AdminDao.ServiceOverview o = today.get(s.id());
        mid.add(Box.createVerticalStrut(12));
        JPanel occ = new JPanel(new BorderLayout(10, 0));
        occ.setOpaque(false);
        occ.setAlignmentX(Component.LEFT_ALIGNMENT);
        occ.add(label(I18n.t("Aujourd'hui"), Theme.font(Font.BOLD, 12), Theme.DARK), BorderLayout.LINE_START);
        ProgressBar bar = new ProgressBar(8);
        double ratio = o == null || o.capacity() == 0 ? 0 : (double) o.booked() / o.capacity();
        bar.setRatio(ratio);
        bar.setFill(ratio >= 0.9 ? Theme.ERROR : ratio >= 0.8 ? Theme.WARNING : Theme.PRIMARY);
        JPanel barBox = new JPanel(new java.awt.GridBagLayout());
        barBox.setOpaque(false);
        java.awt.GridBagConstraints gb = new java.awt.GridBagConstraints();
        gb.fill = java.awt.GridBagConstraints.HORIZONTAL;
        gb.weightx = 1;
        barBox.add(bar, gb);
        occ.add(barBox, BorderLayout.CENTER);
        occ.add(label(o == null || o.capacity() == 0 ? I18n.t("pas de créneau") : o.booked() + " / " + o.capacity(),
                Theme.font(Font.PLAIN, 12), Theme.MUTED), BorderLayout.LINE_END);
        occ.setMaximumSize(new Dimension(Integer.MAX_VALUE, 20));
        mid.add(occ);
        card.add(mid, BorderLayout.CENTER);

        // who runs it, and "Gérer"
        JPanel bottom = new JPanel(new BorderLayout(10, 0));
        bottom.setOpaque(false);
        bottom.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER), BorderFactory.createEmptyBorder(12, 0, 0, 0)));
        JPanel who = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        who.setOpaque(false);
        if (c.firstManager() == null) {
            who.add(label(I18n.t("Aucun responsable affecté"), Theme.font(Font.BOLD, 13), RED));
        } else {
            who.add(new AvatarView(0, c.firstManager(), 28));
            who.add(Box.createHorizontalStrut(8));
            who.add(label(c.firstManager() + (c.managers() > 1 ? I18n.f(" +{0}", c.managers() - 1) : ""),
                    Theme.font(Font.BOLD, 13), Theme.DARK));
        }
        bottom.add(who, BorderLayout.CENTER);
        JButton manage = Buttons.secondary(I18n.t("Gérer"));
        manage.setPreferredSize(new Dimension(manage.getPreferredSize().width + 24, 36));
        manage.getAccessibleContext().setAccessibleName(I18n.f("Gérer le service {0}", name));
        manage.addActionListener(e -> openEditor.accept(s));
        bottom.add(manage, BorderLayout.LINE_END);
        card.add(bottom, BorderLayout.SOUTH);
        return card;
    }

    // =====================================================================
    // Data
    // =====================================================================
    private void reload() {
        new SwingWorker<List<ServiceCard>, Void>() {
            @Override protected List<ServiceCard> doInBackground() throws Exception {
                List<ServiceCard> list = adminDao.serviceCards();
                java.util.Map<Integer, AdminDao.ServiceOverview> map = new java.util.HashMap<>();
                for (AdminDao.ServiceOverview o : adminDao.servicesOverview(java.time.LocalDate.now())) map.put(o.id(), o);
                today = map;
                return list;
            }
            @Override protected void done() {
                try {
                    cards = get();
                    rebuildGrid();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    setMessage(I18n.t("Impossible de charger les services."), true);
                }
            }
        }.execute();
    }

    private void rebuildGrid() {
        grid.removeAll();
        long open = cards.stream().filter(c -> c.service().active()).count();
        long noManager = cards.stream().filter(c -> c.service().active() && c.firstManager() == null).count();
        int booked = 0, capacity = 0;
        for (AdminDao.ServiceOverview o : today.values()) { booked += o.booked(); capacity += o.capacity(); }
        tiles[0].set(String.valueOf(cards.size()), I18n.f("{0} fermés", cards.size() - open));
        tiles[1].set(String.valueOf(open), I18n.t("visibles par les étudiants"));
        tiles[2].set(String.valueOf(noManager), noManager == 0 ? I18n.t("tous ont un responsable") : I18n.t("à affecter"));
        tiles[3].set(booked + " / " + capacity, I18n.t("places réservées aujourd'hui"));
        String q = search.getText().strip().toLowerCase(I18n.locale());
        List<ServiceCard> shown = new java.util.ArrayList<>();
        for (ServiceCard c : cards) {
            Service s = c.service();
            if (filter == 1 && !s.active() || filter == 2 && s.active() || filter == 3 && !(s.active() && c.firstManager() == null)) continue;
            String hay = (s.name() + " " + I18n.data(s.name()) + " " + (s.location() == null ? "" : s.location()) + " "
                    + (c.firstManager() == null ? "" : c.firstManager())).toLowerCase(I18n.locale());
            if (!q.isEmpty() && !hay.contains(q)) continue;
            shown.add(c);
        }
        count.setText(shown.size() == cards.size() ? I18n.f("{0} services", cards.size()) : I18n.f("{0} sur {1} services", shown.size(), cards.size()));
        for (int i = 0; i < shown.size(); i++) grid.add(serviceCard(i + 1, shown.get(i)));
        if (shown.isEmpty()) grid.add(label(I18n.t("Aucun service ne correspond."), Theme.font(Font.PLAIN, 14), Theme.MUTED));
        if (shown.size() % 2 == 1 || shown.isEmpty()) {
            JPanel filler = new JPanel();
            filler.setOpaque(false);
            grid.add(filler);
        }
        grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, grid.getPreferredSize().height));
        revalidate();
        repaint();
    }

    // =====================================================================
    // Editor
    // =====================================================================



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
        Feedback.fadeIn(message, error ? RED : Theme.SUCCESS);
    }
}