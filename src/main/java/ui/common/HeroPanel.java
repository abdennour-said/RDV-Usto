package ui.common;

import javax.swing.JPanel;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

/** Dark brown banner with soft circles, used at the top of the dashboards. */
public class HeroPanel extends JPanel {
    private static final Color DARK_END = Theme.GRADIENT_END;

    public HeroPanel() { setOpaque(false); }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth(), h = getHeight();
        g2.setPaint(new GradientPaint(0, 0, Theme.PRIMARY, w, h, DARK_END));
        g2.fillRoundRect(0, 0, w, h, 20, 20);
        g2.setClip(new RoundRectangle2D.Float(0, 0, w, h, 20, 20));
        g2.setColor(new Color(255, 255, 255, 14));
        g2.fillOval(w - 340, -100, 300, 300);
        g2.fillOval(w - 190, 30, 260, 260);
        g2.dispose();
    }
}