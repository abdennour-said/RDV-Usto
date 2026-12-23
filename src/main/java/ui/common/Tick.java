package ui.common;

import javax.swing.JComponent;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;

/**
 * Check box drawn by hand, used in table rows and headers: a white rounded square, a brown one with a
 * white tick when checked, and a dash when only some rows are checked.
 */
public class Tick extends JComponent {
    public static final int OFF = 0, ON = 1, SOME = 2;

    private final int state;
    private final boolean hover;
    private final boolean onDark;

    public Tick(int state, boolean hover, boolean onDark) {
        this.state = state;
        this.hover = hover;
        this.onDark = onDark;
        setPreferredSize(new Dimension(30, 30));
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        int x = (getWidth() - 22) / 2, y = (getHeight() - 22) / 2;

        if (hover && state == OFF) {                           // soft halo while the mouse is over it
            g2.setColor(Theme.ACCENT);
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.16f));
            g2.fillRoundRect(x - 3, y - 3, 28, 28, 12, 12);
            g2.setComposite(AlphaComposite.SrcOver);
        }
        if (state == OFF) {
            g2.setColor(Theme.isDark() ? Theme.SOFT : Color.WHITE);   // an empty box: white, or dark grey in dark mode
            g2.fillRoundRect(x, y, 22, 22, 8, 8);
            g2.setColor(hover ? Theme.ACCENT : Theme.DISABLED);
            g2.setStroke(new BasicStroke(1.8f));
            g2.drawRoundRect(x, y, 21, 21, 8, 8);
        } else {
            g2.setColor(onDark ? Theme.ACCENT : Theme.PRIMARY);
            g2.fillRoundRect(x, y, 22, 22, 8, 8);
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D.Float mark = new Path2D.Float();
            if (state == ON) {
                mark.moveTo(x + 5.5, y + 11.5);
                mark.lineTo(x + 9.5, y + 15.5);
                mark.lineTo(x + 16.5, y + 6.5);
            } else {
                mark.moveTo(x + 6, y + 11);
                mark.lineTo(x + 16, y + 11);
            }
            g2.draw(mark);
        }
        g2.dispose();
    }
}