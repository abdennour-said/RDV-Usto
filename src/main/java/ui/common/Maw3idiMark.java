package ui.common;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/**
 * Maw3idi's face: a little calendar page (two rings on top) with two eyes, a smile and a small spark.
 * "Maw3idi" means "my appointment", so the assistant is a friendly appointment page.
 *
 * Drawn on a 24 x 24 grid, so it stays sharp at any size. {@code lookX}/{@code lookY} move the eyes
 * (-1..1: the assistant looks at what you type, or up while it thinks), {@code blink} closes them
 * (0 open .. 1 closed) and {@code spark} turns the spark (radians).
 */
public final class Maw3idiMark {
    private Maw3idiMark() {}

    /** Outline version (side menu): lines in one colour. */
    public static void outline(Graphics2D g, Color c) {
        g.setColor(c);
        g.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new RoundRectangle2D.Float(3, 5, 16, 16, 5, 5));
        g.drawLine(7, 3, 7, 7);
        g.drawLine(15, 3, 15, 7);
        g.fill(new Ellipse2D.Float(7.2f, 11, 2.4f, 2.6f));
        g.fill(new Ellipse2D.Float(12.4f, 11, 2.4f, 2.6f));
        g.draw(new Arc2D.Float(7.5f, 12.5f, 7, 5, 200, 140, Arc2D.OPEN));
        sparkShape(g, 20, 5, 3.2f, 0, true);
    }

    /**
     * Filled version (round button, chat avatar, page header): the page in {@code page}, the face in
     * {@code face}, the spark in {@code spark}.
     */
    public static void filled(Graphics2D g, Color page, Color face, Color sparkColor,
                              float lookX, float lookY, float blink, double spin) {
        g.setColor(page);
        g.fill(new RoundRectangle2D.Float(3, 5.5f, 16, 15.5f, 5.5f, 5.5f));
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(7, 3, 7, 7);
        g.drawLine(15, 3, 15, 7);
        g.setColor(face);
        float ex = lookX * 1.1f, ey = lookY * 1.0f;
        float h = Math.max(0.35f, 2.8f * (1 - blink));
        g.fill(new Ellipse2D.Float(7.1f + ex, 11.6f + ey + (2.8f - h) / 2, 2.4f, h));
        g.fill(new Ellipse2D.Float(12.5f + ex, 11.6f + ey + (2.8f - h) / 2, 2.4f, h));
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Arc2D.Float(7.8f + ex * 0.5f, 13.4f, 6.4f, 4.4f, 200, 140, Arc2D.OPEN));
        g.setColor(sparkColor);
        sparkShape(g, 20.2f, 4.6f, 3.6f, spin, false);
    }

    private static void sparkShape(Graphics2D g, float cx, float cy, float r, double spin, boolean line) {
        Path2D s = new Path2D.Float();
        float k = r * 0.22f;
        s.moveTo(0, -r);
        s.quadTo(k, -k, r, 0);
        s.quadTo(k, k, 0, r);
        s.quadTo(-k, k, -r, 0);
        s.quadTo(-k, -k, 0, -r);
        s.closePath();
        Graphics2D g2 = (Graphics2D) g.create();
        g2.translate(cx, cy);
        g2.rotate(spin);
        if (line) {
            g2.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.draw(s);
        } else {
            g2.fill(s);
        }
        g2.dispose();
    }

    /** A still, filled icon of any size, on a round tinted badge (chat avatar). */
    public static Icon badge(int size) {
        return new Icon() {
            @Override public int getIconWidth() { return size; }
            @Override public int getIconHeight() { return size; }
            @Override public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.translate(x, y);
                g2.setColor(Theme.PRIMARY);
                g2.fill(new Ellipse2D.Float(0, 0, size, size));
                float s = size / 24f * 0.72f;
                g2.translate(size * 0.13, size * 0.15);
                g2.scale(s, s);
                filled(g2, Color.WHITE, Theme.PRIMARY, new Color(0xFFD36E), 0, 0, 0, 0);
                g2.dispose();
            }
        };
    }
}
