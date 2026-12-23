package ui.common;

import javax.swing.JComponent;
import javax.swing.JLayeredPane;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;

/**
 * "Liquid glass" transitions (Apple's material, as in Instagram or Strava): the view you leave frosts over and
 * drifts away, the new one comes out of the frost into focus, and a soft light sweeps across the glass on the
 * way. Nothing blocks the mouse: the new view is already live underneath. With reduced motion, the change is
 * immediate.
 */
public final class Glass {
    private Glass() {}

    /** A sharp picture of the component as it is on screen (Retina: at the screen's own scale). */
    public static BufferedImage snapshot(Component c) {
        return Transitions.snapshot(c);
    }

    /**
     * Plays the transition over {@code bounds} of {@code stage}: {@code before} is the old view; the new one
     * ({@code after}) must already be in place. {@code direction}: 1 = forward (old view leaves to the start
     * side), -1 = back, 0 = no sideways drift (page changes).
     */
    public static void morph(JLayeredPane stage, Rectangle bounds, BufferedImage before, Component after, int direction) {
        morph(stage, bounds, before, after, direction, 0.46);
    }

    /** The same, with its own speed: {@code response} in seconds (a smaller value is quicker). */
    public static void morph(JLayeredPane stage, Rectangle bounds, BufferedImage before, Component after, int direction,
                             double response) {
        if (Motion.reduced() || before == null) return;
        BufferedImage next = after != null && after.getWidth() > 0 ? Transitions.snapshot(after) : null;
        Morph m = new Morph(before, next, direction * (stage.getComponentOrientation().isLeftToRight() ? 1 : -1), backdrop(stage));
        m.setBounds(bounds);
        stage.add(m, Integer.valueOf(JLayeredPane.DEFAULT_LAYER + 1));
        Motion.Spring s = new Motion.Spring(0, 1.0, response, 0.004, v -> {
            m.p = (float) Math.max(0, Math.min(1, v));
            m.repaint();
        });
        s.then(() -> {
            stage.remove(m);
            stage.repaint(m.getBounds());
        });
        s.animateTo(1);
    }

    /** The colour behind the views: the first opaque parent's background (the page's grey). */
    private static Color backdrop(Component c) {
        for (Component k = c; k != null; k = k.getParent()) if (k.isOpaque() && k.getBackground() != null) return k.getBackground();
        return Theme.CREAM;
    }

    /** A soft blur: the picture shrunk in steps (each one smooths it), then a light box blur. */
    static BufferedImage frosted(BufferedImage src, int factor) {
        BufferedImage img = src;
        int target = Math.max(8, src.getWidth() / factor);
        while (img.getWidth() / 2 >= target) {
            int w = Math.max(1, img.getWidth() / 2), h = Math.max(1, img.getHeight() / 2);
            BufferedImage half = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = half.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(img, 0, 0, w, h, null);
            g.dispose();
            img = half;
        }
        float[] k = new float[9];
        java.util.Arrays.fill(k, 1f / 9f);
        BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
        new ConvolveOp(new Kernel(3, 3, k), ConvolveOp.EDGE_NO_OP, null).filter(img, out);
        return out;
    }

    private static final class Morph extends JComponent {
        private final BufferedImage before, beforeSoft, afterSoft;
        private final int dir;
        private final Color base;
        float p;

        Morph(BufferedImage before, BufferedImage after, int dir) { this(before, after, dir, Theme.CREAM); }

        Morph(BufferedImage before, BufferedImage after, int dir, Color base) {
            this.base = base;
            this.before = before;
            this.beforeSoft = frosted(before, 14);
            this.afterSoft = after == null ? null : frosted(after, 14);
            this.dir = dir;
            setOpaque(false);
        }

        @Override public boolean contains(int x, int y) { return false; }   // clicks go to the new view

        private static float smooth(float a, float b, float x) {
            float t = Math.max(0, Math.min(1, (x - a) / (b - a)));
            return t * t * (3 - 2 * t);
        }

        @Override protected void paintComponent(java.awt.Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            float glass = (float) Math.sin(Math.PI * p);                  // strongest half-way

            // 1. the glass covers the new view (live underneath), which shows through frosted, then clears into focus
            float cover = 1 - smooth(0.3f, 1f, p);
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, cover));
            g2.setColor(base);
            g2.fillRect(0, 0, w, h);
            if (afterSoft != null) {
                float veil = cover * smooth(0.05f, 0.45f, p);
                g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, veil));
                g2.drawImage(afterSoft, 0, 0, w, h, null);
            }
            // 2. the frosted glass itself: a light (or dark) milky layer
            g2.setComposite(AlphaComposite.SrcOver);
            Color milk = Theme.isDark() ? new Color(30, 30, 34) : new Color(250, 250, 252);
            g2.setColor(new Color(milk.getRed(), milk.getGreen(), milk.getBlue(), Math.round(90 * glass * cover)));
            g2.fillRect(0, 0, w, h);

            // 3. the old view: blurs, fades, drifts a little and sinks back
            float gone = smooth(0f, 0.62f, p);
            if (gone < 1) {
                Graphics2D a = (Graphics2D) g2.create();
                double scale = 1 - 0.035 * p;
                AffineTransform t = new AffineTransform();
                t.translate(w / 2.0 - dir * 46 * p, h / 2.0);
                t.scale(scale, scale);
                t.translate(-w / 2.0, -h / 2.0);
                a.transform(t);
                float blur = Math.min(1, p * 2.2f);
                a.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (1 - gone) * (1 - blur)));
                a.drawImage(before, 0, 0, w, h, null);
                a.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (1 - gone) * blur));
                a.drawImage(beforeSoft, 0, 0, w, h, null);
                a.dispose();
            }

            // 4. the light sweeping across the glass
            if (glass > 0.01f) {
                float x = -0.4f * w + 1.8f * w * p;
                float band = Math.max(120, w * 0.32f);
                Graphics2D s = (Graphics2D) g2.create();
                s.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.55f * glass));
                s.rotate(Math.toRadians(-18), w / 2.0, h / 2.0);
                Color clear = new Color(255, 255, 255, 0), light = new Color(255, 255, 255, Theme.isDark() ? 40 : 120);
                s.setPaint(new LinearGradientPaint(x, 0, x + band, 0, new float[]{0f, 0.5f, 1f}, new Color[]{clear, light, clear}));
                s.fillRect(-w, -h, 3 * w, 3 * h);
                s.dispose();
            }
            g2.dispose();
        }
    }
}
