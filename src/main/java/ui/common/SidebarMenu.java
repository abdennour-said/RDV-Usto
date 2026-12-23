package ui.common;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The side menu of the three role windows: one entry per screen, each with its line icon, then
 * "Se déconnecter" at the bottom. Entries are real buttons (Tab, Space/Enter, read by screen readers).
 *
 * Look: idle = grey icon and text; hover = light accent tint; selected = accent tint, a small accent bar
 * on the left edge, bold text and a primary-coloured icon. "Se déconnecter" turns red on hover.
 *
 * Width: the user drags the menu's edge (between {@link #MIN} and {@link #MAX} pixels); below
 * {@link #SNAP} it snaps to icons only, the names then appear as tooltips. The arrow button at the top
 * (or a double click on the edge) folds and unfolds it. The width is remembered on this computer.
 */
public class SidebarMenu extends JPanel {

    public record Entry(String key, String label) {}

    private static final String LOGOUT = "__logout";

    private final List<Item> items = new ArrayList<>();
    private final Map<String, Integer> badges = new HashMap<>();
    private final Consumer<String> onSelect;
    private String activeKey;

    // ---------- width (drag the edge) ----------
    static final int MIN = 76, MAX = 340, DEFAULT = 255, SNAP = 150;
    private static final int EDGE = 7;                       // pixels of the edge that can be dragged
    private static final java.util.prefs.Preferences PREFS = java.util.prefs.Preferences.userNodeForPackage(SidebarMenu.class);
    private int width = Math.max(MIN, Math.min(MAX, PREFS.getInt("sidebar_width", DEFAULT)));
    private int lastWide = Math.max(SNAP, PREFS.getInt("sidebar_wide_width", DEFAULT));   // width to come back to
    private JPanel eyebrowLabel;
    private final JPanel foot = new JPanel(new java.awt.BorderLayout(6, 0));
    private javax.swing.JComponent userCard;
    private FoldButton fold;
    private boolean edgeHover, dragging;
    private int dragStartX, dragStartWidth;
    private Item logoutItem;

    /** The width where every name (in bold, as when selected) and its count fit without "…". */
    private int fitWidth() {
        FontMetrics fm = getFontMetrics(Theme.font(Font.BOLD, 14));
        int widest = 0;
        List<Item> all = new java.util.ArrayList<>(items);
        if (logoutItem != null) all.add(logoutItem);
        for (Item it : all) widest = Math.max(widest, fm.stringWidth(it.label) + (badges.getOrDefault(it.key, 0) > 0 ? 44 : 10));
        int eyebrow = eyebrowLabel == null ? 0 : eyebrowLabel.getPreferredSize().width + 30;   // + the fold arrow
        if (userCard != null) all.remove(logoutItem);            // then "Se déconnecter" is an icon beside the person
        return Math.min(MAX, Math.max(32 + 46 + widest + 2, 32 + eyebrow));
    }

    /** True when only the icons are shown. */
    public boolean compact() { return width <= MIN; }

    public SidebarMenu(String eyebrow, List<Entry> entries, String activeKey,
                       Consumer<String> onSelect, Runnable onLogout) {
        this.onSelect = onSelect;
        this.activeKey = activeKey;
        setLayout(new RtlBoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(Theme.SIDEBAR);
        // the top of the menu: the university's logo, its name and the space (as in USTO-Pay)
        JPanel eb = new JPanel(new java.awt.GridBagLayout());
        eb.setOpaque(false);
        java.awt.GridBagConstraints gc = new java.awt.GridBagConstraints();
        javax.swing.Icon logo = Assets.logo(40);
        if (logo != null) {
            gc.insets = new java.awt.Insets(0, 0, 0, 10);
            eb.add(new JLabel(logo), gc);
        }
        JPanel names = new JPanel();
        names.setOpaque(false);
        names.setLayout(new RtlBoxLayout(names, BoxLayout.Y_AXIS));
        JLabel brand = new JLabel(Brand.shortName());
        brand.setFont(Theme.font(Font.BOLD, 17));
        brand.setForeground(Theme.DARK);
        JLabel space = new JLabel(eyebrow);
        space.setFont(Theme.font(Font.PLAIN, 12));
        space.setForeground(Theme.MUTED);
        names.add(brand);
        names.add(space);
        gc = new java.awt.GridBagConstraints();
        gc.gridx = 1;
        gc.weightx = 1;
        gc.anchor = java.awt.GridBagConstraints.LINE_START;
        eb.add(names, gc);
        eb.getAccessibleContext().setAccessibleName(Brand.shortName() + ", " + eyebrow);
        eyebrowLabel = eb;
        fold = new FoldButton();
        JPanel top = new JPanel(new java.awt.BorderLayout());
        top.setOpaque(false);
        top.setAlignmentX(Component.LEFT_ALIGNMENT);
        top.add(eb, java.awt.BorderLayout.CENTER);
        top.add(fold, java.awt.BorderLayout.LINE_END);
        top.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        add(top);
        add(Box.createVerticalStrut(22));
        installEdgeDrag();

        for (Entry e : entries) {
            Item it = new Item(e.key(), e.label(), () -> select(e.key()));
            items.add(it);
            add(it);
            add(Box.createVerticalStrut(4));
        }

        add(Box.createVerticalGlue());
        logoutItem = new Item(LOGOUT, I18n.t("Se déconnecter"), onLogout);
        // the bottom of the menu: the signed-in person (see showUser), then "Se déconnecter"
        foot.setOpaque(false);
        foot.setAlignmentX(Component.LEFT_ALIGNMENT);
        foot.add(logoutItem, java.awt.BorderLayout.CENTER);
        foot.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
        add(foot);
        // with names shown, the menu is never narrower than its longest name (no "Tableau de b…")
        if (!compact()) width = Math.max(width, fitWidth());
        lastWide = Math.max(lastWide, fitWidth());
        applyWidth();
    }

    // =====================================================================
    // Width: drag the edge, fold / unfold
    // =====================================================================
    private boolean ltr() { return getComponentOrientation().isLeftToRight(); }

    /** The edge next to the page: right edge, or left edge in Arabic (the menu is then on the right). */
    private boolean onEdge(int x) { return ltr() ? x >= getWidth() - EDGE : x <= EDGE; }

    private void installEdgeDrag() {
        java.awt.event.MouseAdapter m = new java.awt.event.MouseAdapter() {
            @Override public void mouseMoved(java.awt.event.MouseEvent e) {
                boolean on = onEdge(e.getX());
                if (on != edgeHover) {
                    edgeHover = on;
                    setCursor(on ? Cursor.getPredefinedCursor(ltr() ? Cursor.E_RESIZE_CURSOR : Cursor.W_RESIZE_CURSOR) : Cursor.getDefaultCursor());
                    setToolTipText(on ? I18n.t("Glissez pour élargir ou réduire le menu (double-clic : replier)") : null);
                    repaint();
                }
            }
            @Override public void mouseExited(java.awt.event.MouseEvent e) {
                if (!dragging && edgeHover) {
                    edgeHover = false;
                    setCursor(Cursor.getDefaultCursor());
                    repaint();
                }
            }
            @Override public void mousePressed(java.awt.event.MouseEvent e) {
                if (!onEdge(e.getX())) return;
                dragging = true;
                dragStartX = e.getXOnScreen();
                dragStartWidth = width;
            }
            @Override public void mouseDragged(java.awt.event.MouseEvent e) {
                if (!dragging) return;
                int delta = e.getXOnScreen() - dragStartX;
                int w = dragStartWidth + (ltr() ? delta : -delta);
                setMenuWidth(w < SNAP ? MIN : Math.min(MAX, Math.max(fitWidth(), w)));   // below SNAP: icons only; never cuts a name
            }
            @Override public void mouseReleased(java.awt.event.MouseEvent e) {
                if (!dragging) return;
                dragging = false;
                remember();
            }
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2 && onEdge(e.getX())) toggleFold();
            }
        };
        addMouseListener(m);
        addMouseMotionListener(m);
    }

    /** Folds to icons only, or unfolds to the last wide width. */
    public void toggleFold() {
        int to = compact() ? lastWide : MIN;
        // a spring from the current width (Apple: interruptible; a second click mid-way turns it back smoothly)
        if (foldSpring == null) foldSpring = new Motion.Spring(width, 1.0, Motion.SHEET, 0.5, v -> {
            int w = (int) Math.round(v);
            if (w != width) {
                width = w;                                    // lastWide is kept: it is where an unfold goes back to
                applyWidth();
            }
        });
        else if (!foldSpring.moving()) foldSpring.jumpTo(width);
        foldSpring.then(this::remember);
        foldSpring.animateTo(to);
    }

    private Motion.Spring foldSpring;

    private void setMenuWidth(int w) {
        if (w == width) return;
        width = w;
        if (!compact()) lastWide = w;
        applyWidth();
    }

    private void remember() {
        PREFS.putInt("sidebar_width", width);
        PREFS.putInt("sidebar_wide_width", lastWide);
    }

    private void applyWidth() {
        boolean c = compact();
        setPreferredSize(new Dimension(width, 0));
        setMinimumSize(new Dimension(width, 0));
        setBorder(BorderFactory.createEmptyBorder(24, c ? 10 : 16, 20, c ? 10 : 16));
        eyebrowLabel.setVisible(!c);
        if (userCard != null) {                                  // folded: the photo above the logout icon
            foot.removeAll();
            foot.setLayout(c ? new java.awt.GridLayout(2, 1, 0, 6) : new java.awt.BorderLayout(6, 0));
            if (c) {
                foot.add(userCard);
                foot.add(logoutItem);
            } else {
                foot.add(userCard, java.awt.BorderLayout.CENTER);
                foot.add(logoutItem, java.awt.BorderLayout.LINE_END);
            }
            foot.setMaximumSize(new Dimension(Integer.MAX_VALUE, c ? 100 : 52));
            if (userCard instanceof UserCard u) u.setCompact(c);
        }
        java.awt.Container top = fold.getParent();               // folded: the arrow alone, centred
        if (top != null) {
            top.remove(fold);
            if (c) {
                top.add(fold, java.awt.BorderLayout.CENTER);
            } else {
                // unfolded: the logo and names back in the middle (the arrow had taken their place there,
                // so without this they kept the tiny size they had while folding: a cut logo, no name)
                top.remove(eyebrowLabel);
                top.add(eyebrowLabel, java.awt.BorderLayout.CENTER);
                top.add(fold, java.awt.BorderLayout.LINE_END);
            }
        }
        fold.refresh();
        for (Component k : getComponents()) k.repaint();
        revalidate();
        repaint();
        if (getParent() != null) {
            getParent().revalidate();
            getParent().repaint();
        }
    }

    /** The separator line on the page side, darker while the edge is hovered or dragged. */
    @Override protected void paintChildren(Graphics g) {
        super.paintChildren(g);
        Graphics2D g2 = (Graphics2D) g.create();
        boolean active = edgeHover || dragging;
        g2.setColor(active ? Theme.ACCENT : Theme.isDark() ? Theme.BORDER : new Color(0, 0, 0, 22));
        int w = active ? 3 : 1;
        g2.fillRect(ltr() ? getWidth() - w : 0, 0, w, getHeight());
        g2.dispose();
    }

    /** The small round arrow at the top: « fold (shows icons only) / » unfold. */
    private final class FoldButton extends JButton {
        FoldButton() {
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(28, 28));
            getModel().addChangeListener(e -> repaint());
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
            addActionListener(e -> toggleFold());
        }

        void refresh() {
            String t = compact() ? I18n.t("Déplier le menu") : I18n.t("Replier le menu");
            setToolTipText(t);
            getAccessibleContext().setAccessibleName(t);
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            int d = Math.min(w, h), ox = (w - d) / 2, oy = (h - d) / 2;   // always a circle, even when stretched
            if (getModel().isRollover() || isFocusOwner()) {
                g2.setColor(Theme.HOVER);
                g2.fillOval(ox, oy, d - 1, d - 1);
            }
            if (isFocusOwner()) {
                g2.setColor(Theme.ACCENT);
                g2.setStroke(new BasicStroke(2f));
                g2.drawOval(ox + 1, oy + 1, d - 3, d - 3);
            }
            // chevron: points to the page to unfold, away from it to fold (mirrored in Arabic)
            boolean pointRight = compact() == ltr();
            int cx = w / 2, cy = h / 2;
            g2.setColor(Theme.MUTED);
            g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            int dx = pointRight ? 3 : -3;
            g2.drawPolyline(new int[]{cx - dx, cx + dx, cx - dx}, new int[]{cy - 5, cy, cy + 5}, 3);
            g2.dispose();
        }
    }

    /**
     * Puts the signed-in person at the bottom of the menu (photo, name, role), with "Se déconnecter" as an
     * icon beside them. {@code open} (may be null) opens their own page when the card is clicked.
     */
    public void showUser(model.User user, Runnable open) {
        userCard = new UserCard(user, open);
        logoutItem.iconOnly = true;
        logoutItem.setPreferredSize(new Dimension(44, 44));
        logoutItem.setMaximumSize(new Dimension(44, 44));
        applyWidth();
    }

    /** The person at the bottom of the menu: a real button when it opens their page. */
    private final class UserCard extends JButton {
        private final JPanel texts = new JPanel();

        UserCard(model.User u, Runnable open) {
            setLayout(new java.awt.GridBagLayout());
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
            java.awt.GridBagConstraints g = new java.awt.GridBagConstraints();
            g.insets = new java.awt.Insets(0, 0, 0, 10);
            add(new AvatarView(u.id(), u.fullName(), 38, Theme.PRIMARY, Color.WHITE), g);
            texts.setOpaque(false);
            texts.setLayout(new RtlBoxLayout(texts, BoxLayout.Y_AXIS));
            JLabel name = new JLabel(u.fullName());
            name.setFont(Theme.font(Font.BOLD, 13));
            name.setForeground(Theme.DARK);
            JLabel role = new JLabel(TopBar.roleLabel(u.role()));
            role.setFont(Theme.font(Font.PLAIN, 12));
            role.setForeground(Theme.MUTED);
            texts.add(name);
            texts.add(role);
            g = new java.awt.GridBagConstraints();
            g.gridx = 1;
            g.weightx = 1;
            g.fill = java.awt.GridBagConstraints.HORIZONTAL;
            add(texts, g);
            String page = I18n.t("Mon compte");
            setToolTipText(open == null ? u.fullName() : page);
            getAccessibleContext().setAccessibleName(open == null ? u.fullName() : u.fullName() + I18n.t(", ouvrir ") + page);
            setEnabled(true);
            setFocusable(open != null);
            if (open != null) {
                setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                addActionListener(e -> open.run());
            }
            getModel().addChangeListener(e -> repaint());
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
        }

        void setCompact(boolean c) { texts.setVisible(!c); }

        @Override public Dimension getPreferredSize() { return getLayout().preferredLayoutSize(this); }
        @Override public Dimension getMinimumSize() { return new Dimension(46, 46); }

        @Override protected void paintComponent(Graphics g) {
            if (!isFocusable()) return;
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (getModel().isRollover() || getModel().isPressed()) {
                g2.setColor(Theme.SIDEBAR_SELECTED);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            }
            if (isFocusOwner()) {
                g2.setColor(Theme.ACCENT);
                g2.setStroke(new BasicStroke(2f));
                g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 12, 12);
            }
            g2.dispose();
        }
    }

    /** Shows a small count on the right of an entry (0 hides it), e.g. unread notifications. */
    public void setBadge(String key, int count) {
        badges.put(key, count);
        if (!compact() && width < fitWidth()) setMenuWidth(fitWidth());   // room for the count
        for (Item it : items) {
            it.updateName();
            it.repaint();
        }
    }

    /** The page shown now (its menu key). */
    public String activeKey() { return activeKey; }

    /** The menu entry of {@code key} (for the guide, which points at it), or null. */
    public javax.swing.JComponent itemFor(String key) {
        for (Item it : items) if (it.key.equals(key)) return it;
        return null;
    }

    public void select(String key) {
        this.activeKey = key;
        for (Item it : items) {
            it.updateName();
            it.repaint();
        }
        if (onSelect != null) onSelect.accept(key);
    }

    private static JPanel divider() {
        JPanel line = new JPanel() {
            @Override protected void paintComponent(Graphics g) {
                g.setColor(Theme.BORDER);
                g.fillRect(6, 0, getWidth() - 12, 1);
            }
        };
        line.setOpaque(false);
        line.setAlignmentX(Component.LEFT_ALIGNMENT);
        line.setPreferredSize(new Dimension(100, 1));
        line.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        return line;
    }

    /** One menu entry: a button painted by hand (icon, label, optional count badge). */
    private final class Item extends JButton {
        private final String key, label;
        private final NavIcon icon;
        boolean iconOnly;                                     // "Se déconnecter" beside the person: the icon alone

        Item(String key, String label, Runnable click) {
            this.key = key;
            this.label = label;
            this.icon = new NavIcon(key, 20);
            setAlignmentX(Component.LEFT_ALIGNMENT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setPreferredSize(new Dimension(100, 44));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 44));
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setToolTipText(label);
            getModel().addChangeListener(e -> repaint());
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { repaint(); }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
            addActionListener(e -> { if (click != null) click.run(); });
            updateName();
        }

        /** What a screen reader says: "Notifications, 3 non lues, page actuelle". */
        void updateName() {
            StringBuilder name = new StringBuilder(label);
            int badge = badges.getOrDefault(key, 0);
            if (badge > 0) name.append(", ").append(badge).append(badge > 1 ? I18n.t(" non lues") : I18n.t(" non lue"));
            if (key.equals(activeKey)) name.append(I18n.t(", page actuelle"));
            getAccessibleContext().setAccessibleName(name.toString());
        }

        @Override protected void paintComponent(Graphics g) {
            boolean active = key.equals(activeKey);
            boolean logout = key.equals(LOGOUT);
            boolean hover = getModel().isRollover();
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            boolean rtl = !getComponentOrientation().isLeftToRight();   // Arabic: everything mirrored

            // background: selected tint, hover tint (red tint for "Se déconnecter")
            if (active || hover || getModel().isPressed()) {
                g2.setColor(active ? Theme.SIDEBAR_SELECTED : logout ? Theme.ERROR_BG : Theme.SIDEBAR_SELECTED);
                g2.fillRoundRect(0, 0, w - 1, h - 1, 10, 10);
            }
            // selected: the soft accent fill alone, as in a macOS sidebar (no bar on the edge)
            // keyboard focus ring
            if (isFocusOwner()) {
                g2.setColor(Theme.ACCENT);
                g2.setStroke(new BasicStroke(2f));
                g2.drawRoundRect(1, 1, w - 3, h - 3, 12, 12);
            }

            Color ink = logout && hover ? Theme.ERROR : active ? Theme.PRIMARY_TEXT : hover ? Theme.DARK : Theme.MUTED;
            icon.setColor(ink);
            if (compact() || iconOnly) {                      // icons only: centred, the count as a small badge
                int ix = (w - 20) / 2, iy = (h - 20) / 2;
                icon.paintIcon(this, g2, ix, iy);
                int badge = badges.getOrDefault(key, 0);
                if (badge > 0) {
                    String n = badge > 9 ? "9+" : String.valueOf(badge);
                    g2.setFont(Theme.font(Font.BOLD, 9));
                    FontMetrics bf = g2.getFontMetrics();
                    int bw = Math.max(15, bf.stringWidth(n) + 7), bh = 15;
                    int bx = rtl ? ix - 6 : ix + 20 - bw + 6, by = iy - 6;
                    g2.setColor(Theme.ERROR);
                    g2.fillRoundRect(bx, by, bw, bh, bh, bh);
                    g2.setColor(Theme.isDark() ? Theme.SURFACE : Color.WHITE);
                    g2.drawString(n, bx + (bw - bf.stringWidth(n)) / 2, by + Theme.baseline(bf, bh));
                }
                g2.dispose();
                return;
            }
            icon.paintIcon(this, g2, rtl ? w - 14 - 20 : 14, (h - 20) / 2);

            g2.setFont(Theme.font(active ? Font.BOLD : Font.PLAIN, 14));
            g2.setColor(active ? Theme.PRIMARY_TEXT : hover ? Theme.DARK : Theme.DARK);
            FontMetrics fm = g2.getFontMetrics();
            // a narrow menu: the name ends with "…" (the full name stays in the tooltip)
            int room = w - 46 - (badges.getOrDefault(key, 0) > 0 ? 44 : 10);
            String shown = label;
            if (fm.stringWidth(shown) > room) {
                while (shown.length() > 1 && fm.stringWidth(shown + "…") > room) shown = shown.substring(0, shown.length() - 1);
                shown = shown.strip() + "…";
            }
            g2.drawString(shown, rtl ? w - 46 - fm.stringWidth(shown) : 46, Theme.baseline(fm, h));

            int badge = badges.getOrDefault(key, 0);
            if (badge > 0) {
                String n = badge > 99 ? "99+" : String.valueOf(badge);
                g2.setFont(Theme.font(Font.BOLD, 11));
                FontMetrics bf = g2.getFontMetrics();
                int bw = Math.max(22, bf.stringWidth(n) + 12), bh = 20;
                int bx = rtl ? 12 : w - bw - 12, by = (h - bh) / 2;
                g2.setColor(Theme.ERROR);
                g2.fillRoundRect(bx, by, bw, bh, bh, bh);
                g2.setColor(Theme.isDark() ? Theme.SURFACE : Color.WHITE);   // dark number on the lighter red of dark mode
                g2.drawString(n, bx + (bw - bf.stringWidth(n)) / 2, by + Theme.baseline(bf, bh));
            }
            g2.dispose();
        }
    }
}
