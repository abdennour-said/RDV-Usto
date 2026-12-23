package ui.common;

import javax.swing.AbstractAction;
import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.ActionEvent;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.geom.Area;
import java.awt.geom.RoundRectangle2D;
import java.util.List;
import java.util.function.Consumer;

/**
 * The step-by-step guide: the window is dimmed except the part being explained (a menu entry, a
 * button, a card), which is circled; a card next to it says what it does and its rules. When a step
 * belongs to another page, that page opens first. Keyboard: → or Entrée next, ← back, Échap to quit;
 * a screen reader reads each step (the "Suivant" button has the focus and carries the text).
 */
public final class GuideOverlay extends JComponent {
    private final JFrame frame;
    private final SidebarMenu menu;
    private final List<GuideSteps.Step> steps;
    private final Consumer<String> openPage;
    private final Runnable onEnd;
    private final Component previousGlass;
    private final ComponentAdapter follow = new ComponentAdapter() {
        @Override public void componentResized(ComponentEvent e) { place(); }
    };

    private final JPanel card = new RoundedPanel(18, Theme.SURFACE, Theme.WARM_BORDER);
    private final JLabel progress = new JLabel();
    private final JLabel title = new JLabel();
    private final JLabel text = new JLabel();
    private final JPanel dots = new JPanel(new FlowLayout(FlowLayout.LEADING, 5, 0));
    private final JButton back = Buttons.secondary(I18n.t("Précédent"));
    private final JButton next = Buttons.primary(I18n.t("Suivant"));
    private final JButton skip = new JButton(I18n.t("Passer le guide"));
    private int index = -1;
    private Rectangle hole;                               // the highlighted part, in this component's coordinates

    /**
     * Shows the guide over {@code frame}.
     * @param openPage opens a page of the window by its menu key
     * @param onEnd    runs when the guide is finished or skipped
     */
    public static void start(JFrame frame, SidebarMenu menu, List<GuideSteps.Step> steps, Consumer<String> openPage, Runnable onEnd) {
        if (frame.getGlassPane() instanceof GuideOverlay) return;          // already running
        new GuideOverlay(frame, menu, steps, openPage, onEnd).go(0);
    }

    private GuideOverlay(JFrame frame, SidebarMenu menu, List<GuideSteps.Step> steps, Consumer<String> openPage, Runnable onEnd) {
        this.frame = frame;
        this.menu = menu;
        this.steps = steps;
        this.openPage = openPage;
        this.onEnd = onEnd;
        this.previousGlass = frame.getGlassPane();
        setLayout(null);
        setOpaque(false);
        // the dimmed part catches the clicks: nothing underneath is pressed by accident
        addMouseListener(new MouseAdapter() {});
        addMouseMotionListener(new MouseAdapter() {});
        buildCard();
        add(card);
        key("RIGHT", () -> go(index + 1));
        key("LEFT", () -> go(index - 1));
        key("ESCAPE", this::end);
        frame.setGlassPane(this);
        setVisible(true);
        frame.addComponentListener(follow);
    }

    private void key(String stroke, Runnable r) {
        getInputMap(WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(stroke), "guide" + stroke);
        getActionMap().put("guide" + stroke, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { r.run(); }
        });
    }

    private void buildCard() {
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(18, 22, 16, 22));
        card.applyComponentOrientation(I18n.rtl() ? java.awt.ComponentOrientation.RIGHT_TO_LEFT : java.awt.ComponentOrientation.LEFT_TO_RIGHT);
        progress.setFont(Theme.font(Font.BOLD, 11));
        progress.setForeground(Theme.ACCENT);
        title.setFont(Theme.font(Font.BOLD, 18));
        title.setForeground(Theme.DARK);
        text.setFont(Theme.font(Font.PLAIN, 13));
        text.setForeground(Theme.DARK);
        dots.setOpaque(false);
        for (JComponent c : new JComponent[]{progress, title, text, dots}) c.setAlignmentX(I18n.rtl() ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT);
        card.add(progress);
        card.add(Box.createVerticalStrut(6));
        card.add(title);
        card.add(Box.createVerticalStrut(8));
        card.add(text);
        card.add(Box.createVerticalStrut(14));

        skip.putClientProperty("JButton.buttonType", "borderless");
        skip.setFont(Theme.font(Font.PLAIN, 12));
        skip.setForeground(Theme.MUTED);
        skip.setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
        skip.addActionListener(e -> end());
        back.addActionListener(e -> go(index - 1));
        next.addActionListener(e -> go(index + 1));
        for (JButton b : new JButton[]{back, next}) b.setPreferredSize(new Dimension(b.getPreferredSize().width + 12, 38));

        JPanel row = new JPanel(new BorderLayout());
        row.setOpaque(false);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEADING, 0, 0));
        left.setOpaque(false);
        left.add(dots);
        left.add(skip);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.TRAILING, 8, 0));
        right.setOpaque(false);
        right.add(back);
        right.add(next);
        row.add(left, BorderLayout.LINE_START);
        row.add(right, BorderLayout.LINE_END);
        row.setAlignmentX(I18n.rtl() ? Component.RIGHT_ALIGNMENT : Component.LEFT_ALIGNMENT);
        row.applyComponentOrientation(card.getComponentOrientation());
        card.add(row);
        card.getAccessibleContext().setAccessibleName(I18n.t("Guide de l'application"));
    }

    // =====================================================================
    // Steps
    // =====================================================================
    private void go(int i) {
        if (i < 0) return;
        if (i >= steps.size()) {
            end();
            return;
        }
        index = i;
        GuideSteps.Step s = steps.get(i);
        progress.setText(I18n.f("ÉTAPE {0} SUR {1}", i + 1, steps.size()));
        title.setText(s.title());
        text.setText("<html><div" + I18n.htmlAlign() + " style='width:300px'>" + arabicWords(s.text()) + "</div></html>");
        back.setEnabled(i > 0);
        next.setText(i == steps.size() - 1 ? I18n.t("Terminer") : I18n.t("Suivant"));
        dots.removeAll();
        for (int d = 0; d < steps.size(); d++) dots.add(new Dot(d == i));
        // what a screen reader says: the step, then the button
        String plain = s.title() + ". " + s.text().replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").strip();
        next.getAccessibleContext().setAccessibleDescription(plain);
        card.getAccessibleContext().setAccessibleDescription(plain);

        // a step on the page already shown: at once. Another page: opened, then the card moves as soon as
        // its target is on screen (no fixed wait), the card staying visible meanwhile.
        boolean otherPage = s.page() != null && (menu == null || !s.page().equals(menu.activeKey()));
        if (otherPage) {
            hole = null;
            repaint();
            openPage.accept(s.page());
        }
        long started = System.currentTimeMillis();
        Timer show = new Timer(otherPage ? 30 : 0, null);
        show.addActionListener(e -> {
            if (index != i) {
                show.stop();
                return;
            }
            Component target = s.target().find(frame, menu);
            boolean ready = s.target() == GuideSteps.Target.NONE || (target != null && target.isShowing() && target.getWidth() > 0);
            if (!ready && System.currentTimeMillis() - started < 900) return;      // the page is still being built
            show.stop();
            if (target instanceof JComponent j && target.isShowing()) j.scrollRectToVisible(new Rectangle(j.getSize()));
            place(true);
            card.setVisible(true);
            next.requestFocusInWindow();
        });
        show.setInitialDelay(0);
        show.start();
    }

    /** In French or English, Arabic words ("العربية") are drawn with the Arabic font: the Latin one has no Arabic letters. */
    private static String arabicWords(String html) {
        if (I18n.rtl()) return html;
        String family = Theme.arabicFont(Font.PLAIN, 13).getFamily();
        return html.replaceAll("([\\u0600-\\u06FF]+(?:\\s+[\\u0600-\\u06FF]+)*)", "<span style='font-family:" + family + "'>$1</span>");
    }

    /** Puts the hole on the step's target and the card beside it (or in the middle when there is none). */
    private void place() { place(false); }

    // the card and the hole glide from where they are to the next step (Apple: motion starts from the
    // current on-screen value, and a quick "Suivant" while it moves just sends it on from there)
    private Rectangle fromCard, toCard, fromHole, toHole;
    private final Motion.Spring glide = new Motion.Spring(1, 1.0, Motion.MOVE, 0.002, this::glideFrame);

    private static Rectangle lerp(Rectangle a, Rectangle b, double p) {
        return new Rectangle((int) Math.round(a.x + (b.x - a.x) * p), (int) Math.round(a.y + (b.y - a.y) * p),
                (int) Math.round(a.width + (b.width - a.width) * p), (int) Math.round(a.height + (b.height - a.height) * p));
    }

    private void glideFrame(double p) {
        if (toCard == null) return;
        card.setBounds(fromCard == null ? toCard : lerp(fromCard, toCard, p));
        hole = toHole == null ? null : fromHole == null ? lerp(new Rectangle((int) toHole.getCenterX(), (int) toHole.getCenterY(), 0, 0), toHole, p)
                : lerp(fromHole, toHole, p);
        card.revalidate();
        repaint();
    }

    /** @param animate glide there (a new step); false: jump (first step, window resized) */
    private void place(boolean animate) {
        if (index < 0) return;
        Component target = steps.get(index).target().find(frame, menu);
        Rectangle newHole = null;
        if (target != null && target.isShowing()) {
            Rectangle r = SwingUtilities.convertRectangle(target.getParent(), target.getBounds(), this);
            r.grow(6, 6);
            newHole = r.intersection(new Rectangle(0, 0, getWidth(), getHeight()));
            if (newHole.isEmpty()) newHole = null;
        }
        Rectangle hole = newHole;
        Dimension d = card.getPreferredSize();
        int w = Math.min(d.width, getWidth() - 40), h = d.height, x, y;
        if (hole == null) {
            x = (getWidth() - w) / 2;
            y = (getHeight() - h) / 2;
        } else {
            boolean ltr = !I18n.rtl();
            int gap = 18;
            // beside the target when there is room (menu entries), else below it, else above
            int sideX = ltr ? hole.x + hole.width + gap : hole.x - w - gap;
            if (sideX >= 12 && sideX + w <= getWidth() - 12 && hole.width < getWidth() / 2) {
                x = sideX;
                y = hole.y + hole.height / 2 - h / 2;
            } else if (hole.y + hole.height + gap + h <= getHeight() - 12) {
                x = hole.x + hole.width / 2 - w / 2;
                y = hole.y + hole.height + gap;
            } else {
                x = hole.x + hole.width / 2 - w / 2;
                y = hole.y - gap - h;
            }
        }
        x = Math.max(12, Math.min(x, getWidth() - w - 12));
        y = Math.max(12, Math.min(y, getHeight() - h - 12));
        Rectangle newCard = new Rectangle(x, y, w, h);
        boolean glideIt = animate && card.isVisible() && card.getWidth() > 0;
        fromCard = glideIt ? card.getBounds() : null;
        fromHole = glideIt ? this.hole : null;
        toCard = newCard;
        toHole = newHole;
        if (glideIt) {
            glide.jumpToQuietly(0);
            glide.animateTo(1);
        } else {
            glide.jumpToQuietly(1);
            glideFrame(1);
        }
    }

    private void end() {
        frame.removeComponentListener(follow);
        setVisible(false);
        frame.setGlassPane(previousGlass);
        previousGlass.setVisible(false);
        if (onEnd != null) onEnd.run();
    }

    private Dimension laidOut;

    /** Re-placed only when the window really changed size (not while the card glides). */
    @Override public void doLayout() {
        if (getSize().equals(laidOut)) return;
        laidOut = getSize();
        place();
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Area dim = new Area(new Rectangle(0, 0, getWidth(), getHeight()));
        RoundRectangle2D spot = hole == null ? null : new RoundRectangle2D.Float(hole.x, hole.y, hole.width, hole.height, 16, 16);
        if (spot != null) dim.subtract(new Area(spot));
        g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.62f));
        g2.setColor(new Color(0x1E140F));
        g2.fill(dim);
        g2.setComposite(AlphaComposite.SrcOver);
        if (spot != null) {
            g2.setColor(Theme.ACCENT);
            g2.setStroke(new BasicStroke(3f));
            g2.draw(spot);
        }
        if (card.isVisible()) Depth.shadow(g2, card.getX(), card.getY(), card.getWidth(), card.getHeight(), 18, 22);   // the card floats
        g2.dispose();
    }

    /** One of the little progress dots under the text. */
    private static final class Dot extends JComponent {
        private final boolean on;
        Dot(boolean on) {
            this.on = on;
            setPreferredSize(new Dimension(on ? 16 : 6, 6));
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(on ? Theme.PRIMARY : Theme.BORDER);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
            g2.dispose();
        }
    }

    // =====================================================================
    // Finding a step's target in the window
    // =====================================================================
    /** The first showing component of {@code root} that matches. */
    static Component find(Container root, java.util.function.Predicate<Component> match) {
        for (Component c : root.getComponents()) {
            if (!c.isShowing()) continue;
            if (match.test(c)) return c;
            if (c instanceof Container k) {
                Component in = find(k, match);
                if (in != null) return in;
            }
        }
        return null;
    }

    /** A button whose text is the translation of {@code frText} (or starts with it). */
    static Component button(JFrame frame, String frText) {
        String t = I18n.t(frText);
        return find(frame.getContentPane(), c -> c instanceof AbstractButton b && b.getText() != null
                && (b.getText().equals(t) || b.getText().startsWith(t)));
    }
}
