package ui.common;

import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

public class RoundedPanel extends JPanel {
    private final int arc;
    private Color fill;
    private Color border;

    public RoundedPanel(int arc, Color fill, Color border) {
        this.arc = arc;
        this.fill = fill;
        this.border = border;
        setOpaque(false);
    }

    /**
     * A plain white card (surface + the usual grey edge) is drawn the USTO-Pay way: bigger corners, no line
     * around it, a soft shadow just under it. In dark mode, where a shadow does not show, a faint edge stays.
     */
    /** A new fill colour (e.g. a chip that changes with a score). */
    public void setFill(Color c) {
        fill = c;
        repaint();
    }

    /** A new edge colour (e.g. the accent while the field inside has the focus). */
    public void setBorderColor(Color c) {
        border = c;
        repaint();
    }

    private boolean card() { return fill == Theme.SURFACE && border == Theme.BORDER && arc >= 14; }

    private int shownArc() { return card() ? Math.max(arc, 20) : arc; }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int a = shownArc(), w = getWidth(), h = getHeight();
        if (card() && !Theme.isDark()) {
            for (int i = 3; i >= 1; i--) {                        // the shadow: three soft layers below the card
                g2.setColor(new Color(0, 0, 0, 5 + (3 - i) * 3));
                g2.fill(new RoundRectangle2D.Float(0, i, w - 1, h - 1 - 3, a + i, a + i));
            }
            g2.setColor(fill);
            g2.fill(new RoundRectangle2D.Float(0, 0, w - 1, h - 1 - 3, a, a));
        } else {
            g2.setColor(fill);
            g2.fill(new RoundRectangle2D.Float(0, 0, w - 1, h - 1, a, a));
        }
        g2.dispose();
    }

    @Override protected void paintChildren(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.clip(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), shownArc(), shownArc()));
        super.paintChildren(g2);
        g2.dispose();
    }

    @Override protected void paintBorder(Graphics g) {
        if (border == null || (card() && !Theme.isDark())) return;
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(border);
        g2.draw(new RoundRectangle2D.Float(0, 0, getWidth() - 1, getHeight() - 1, shownArc(), shownArc()));
        g2.dispose();
    }
}