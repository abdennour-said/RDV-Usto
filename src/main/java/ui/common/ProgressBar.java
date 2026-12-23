package ui.common;

import javax.swing.JComponent;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** Thin horizontal bar: soft track with a rounded fill. */
public class ProgressBar extends JComponent {
    private final int barHeight;
    private double ratio;
    private Color fill;

    public ProgressBar(int barHeight) {
        this.barHeight = barHeight;
        setPreferredSize(new Dimension(100, barHeight));
        setMinimumSize(new Dimension(20, barHeight));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, barHeight));
    }

    public void setRatio(double r) {
        ratio = Math.max(0, Math.min(1, r));
        repaint();
    }

    /** Fixed fill color; with null the color follows the ratio (red above 90 %). */
    public void setFill(Color c) {
        fill = c;
        repaint();
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth(), h = getHeight();
        g2.setColor(Theme.SOFT);
        g2.fillRoundRect(0, 0, w, h, h, h);
        int len = (int) Math.round(w * ratio);
        if (len > 0) {
            g2.setColor(fill != null ? fill : ratio >= 0.9 ? Theme.ERROR : Theme.ACCENT);
            g2.fillRoundRect(0, 0, Math.max(len, h), h, h, h);
        }
        g2.dispose();
    }
}