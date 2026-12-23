package ui.common;

import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/**
 * "Push" transition, as between pages on a phone: the new view slides in from the reading side while the old
 * one moves a little the other way and fades (a parallax), on a spring that settles softly. Nothing blocks
 * the mouse: the new view is already live underneath. With reduced motion, the change is immediate.
 */
public final class Slide {
    private Slide() {}

    /** A sharp picture of the component as it is on screen (Retina: at the screen's own scale). */
    public static BufferedImage snapshot(Component c) {
        return Transitions.snapshot(c);
    }

    /**
     * Plays the slide over {@code bounds} of {@code stage}: {@code before} is the old view; the new one
     * ({@code after}) must already be in place. {@code direction}: 1 = forward (the new view comes from the
     * end side: the right in French, the left in Arabic), -1 = back.
     */
    public static void push(JLayeredPane stage, Rectangle bounds, BufferedImage before, Component after, int direction) {
        if (Motion.reduced() || before == null) return;
        BufferedImage next = after != null && after.getWidth() > 0 ? Transitions.snapshot(after) : null;
        Pane p = new Pane(before, next, direction * (stage.getComponentOrientation().isLeftToRight() ? 1 : -1), backdrop(stage));
        p.setBounds(bounds);
        stage.add(p, Integer.valueOf(JLayeredPane.DEFAULT_LAYER + 1));
        Motion.Spring s = new Motion.Spring(0, 0.86, 0.42, 0.002, v -> {
            p.v = v;
            p.repaint();
        });
        s.then(() -> {
            stage.remove(p);
            stage.repaint(p.getBounds());
        });
        s.animateTo(1);
    }

    /** The colour behind the views: the first opaque parent's background (the page's grey). */
    private static Color backdrop(Component c) {
        for (Component k = c; k != null; k = k.getParent()) if (k.isOpaque() && k.getBackground() != null) return k.getBackground();
        return Theme.CREAM;
    }

    private static final class Pane extends JComponent {
        private final BufferedImage before, after;
        private final int dir;
        private final Color base;
        /** The spring's value: 0 → 1, a touch past 1 before it settles. */
        double v;

        Pane(BufferedImage before, BufferedImage after, int dir, Color base) {
            this.before = before;
            this.after = after;
            this.dir = dir;
            this.base = base;
            setOpaque(false);
        }

        @Override public boolean contains(int x, int y) { return false; }   // clicks go to the new view

        private static float smooth(double a, double b, double x) {
            double t = Math.max(0, Math.min(1, (x - a) / (b - a)));
            return (float) (t * t * (3 - 2 * t));
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            int w = getWidth(), h = getHeight();
            double p = Math.max(0, Math.min(1, v));
            g2.setColor(base);                                   // hides the real new view until the end
            g2.fillRect(0, 0, w, h);

            // the old view: a short drift the other way, fading out early
            float out = 1 - smooth(0, 0.40, p);
            if (out > 0) {
                Graphics2D o = (Graphics2D) g2.create();
                o.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, out));
                o.drawImage(before, (int) Math.round(-dir * w * 0.26 * v), 0, w, h, null);
                o.dispose();
            }
            // the new view: in from the side, all the way, slightly overshooting with the spring
            if (after != null) {
                float in = smooth(0.14, 0.6, p);
                Graphics2D n = (Graphics2D) g2.create();
                n.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, in));
                n.drawImage(after, (int) Math.round(dir * w * 0.42 * (1 - v)), 0, w, h, null);
                n.dispose();
            }
            g2.dispose();
        }
    }
}
