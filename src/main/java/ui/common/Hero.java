package ui.common;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;

/** The blue gradient card at the top of a home page (dashboards, department), with its two soft circles. */
public class Hero extends JPanel {
    public Hero() {
        super(new BorderLayout(24, 0));
        setOpaque(false);
        setAlignmentX(Component.LEFT_ALIGNMENT);
        setBorder(BorderFactory.createEmptyBorder(26, 32, 26, 32));
    }

    @Override protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        int w = getWidth(), h = getHeight();
        Shape shape = new RoundRectangle2D.Float(0, 0, w, h, 24, 24);
        g2.setPaint(new GradientPaint(0, 0, Theme.PRIMARY, w, h, Theme.GRADIENT_END));
        g2.fill(shape);
        g2.clip(shape);
        g2.setColor(new Color(255, 255, 255, 20));
        g2.fill(new Ellipse2D.Float(w - 330, -160, 440, 440));
        g2.setColor(new Color(255, 255, 255, 12));
        g2.fill(new Ellipse2D.Float(-90, h - 90, 220, 220));
        g2.dispose();
    }
}
