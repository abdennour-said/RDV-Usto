package ui.auth;

import ui.common.Motion;

import javax.swing.*;
import javax.swing.plaf.LayerUI;
import java.awt.*;
import java.awt.event.MouseEvent;
import java.awt.geom.Arc2D;

/**
 * The small motions of the sign-in screen, following Emil Kowalski's design-engineering rules:
 * buttons that answer the press, a page that settles in once, a shake on a wrong password,
 * an error that fades in instead of popping, and a spinner while the server answers.
 * Every one of them gives way to "Réduire les animations".
 */
final class LoginMotion {
    private LoginMotion() {}

    // =====================================================================
    // Press: the button sinks a little under the pointer (scale 0.97), springs back on release
    // =====================================================================
    /** Wraps {@code c} so it scales to {@code pressed} while the mouse holds it. Keep sizes on the wrapper. */
    static JLayer<JComponent> pressable(JComponent c, double pressed) {
        JLayer<JComponent> layer = new JLayer<>(c, new PressUI(pressed));
        layer.setAlignmentX(c.getAlignmentX());
        layer.setPreferredSize(c.getPreferredSize());
        layer.setMaximumSize(c.getMaximumSize());
        return layer;
    }

    private static final class PressUI extends LayerUI<JComponent> {
        private final double pressed;
        private double scale = 1;
        private JLayer<?> layer;
        private final Motion.Spring spring = new Motion.Spring(1, 1, Motion.PRESS, 0.0005, v -> {
            scale = v;
            if (layer != null) layer.repaint();
        });

        PressUI(double pressed) { this.pressed = pressed; }

        @Override public void installUI(JComponent c) {
            super.installUI(c);
            layer = (JLayer<?>) c;
            layer.setLayerEventMask(AWTEvent.MOUSE_EVENT_MASK);
        }

        @Override public void uninstallUI(JComponent c) {
            layer.setLayerEventMask(0);
            super.uninstallUI(c);
        }

        @Override protected void processMouseEvent(MouseEvent e, JLayer<? extends JComponent> l) {
            boolean enabled = l.getView().isEnabled();
            switch (e.getID()) {
                case MouseEvent.MOUSE_PRESSED -> { if (enabled && SwingUtilities.isLeftMouseButton(e)) spring.animateTo(pressed); }
                case MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_EXITED -> spring.animateTo(1);   // release is always snappy
                default -> { }
            }
        }

        @Override public void paint(Graphics g, JComponent c) {
            if (scale >= 0.9999) {
                super.paint(g, c);
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            double cx = c.getWidth() / 2.0, cy = c.getHeight() / 2.0;
            g2.translate(cx, cy);
            g2.scale(scale, scale);                            // scales the text and icon too, like a real key
            g2.translate(-cx, -cy);
            super.paint(g2, c);
            g2.dispose();
        }
    }

    // =====================================================================
    // Entrance: the form side fades in and rises 12 px, once, when the window first opens
    // =====================================================================
    /** Wraps the form side. Call {@link Entrance#play()} once the window is on screen. */
    static final class Entrance extends LayerUI<JComponent> {
        private static final int RISE = 12;
        private double progress = 1;                           // 1 = in place (nothing drawn differently)
        private JLayer<?> layer;
        private final Motion.Spring spring = new Motion.Spring(1, 1, 0.45, 0.002, v -> {
            progress = v;
            if (layer != null) layer.repaint();
        });

        JLayer<JComponent> wrap(JComponent c) {
            JLayer<JComponent> l = new JLayer<>(c, this);
            layer = l;
            return l;
        }

        /** Never from nothing: starts at 0 opacity but already close to its place, then settles (ease-out feel). */
        void play() {
            if (Motion.reduced()) return;                      // reduced motion: it is simply there
            spring.jumpToQuietly(0);
            progress = 0;
            spring.animateTo(1);
        }

        @Override public void paint(Graphics g, JComponent c) {
            if (progress >= 0.999) {
                super.paint(g, c);
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            float alpha = (float) Math.max(0, Math.min(1, progress));
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
            g2.translate(0, (1 - progress) * RISE);
            super.paint(g2, c);
            g2.dispose();
        }
    }

    // =====================================================================
    // Shake: "no" in the language of a Mac login window
    // =====================================================================
    /** A short damped side-to-side shake of {@code c} (about 0.4 s). Reduced motion: no shake, the error says it. */
    static void shake(JComponent c) {
        if (Motion.reduced() || c.getParent() == null) return;
        Container parent = c.getParent();
        if (parent != null) parent.validate();                 // the error text first finds its place
        int baseX = c.getX(), y = c.getY();
        long start = System.nanoTime();
        Timer t = new Timer(15, null);
        t.addActionListener(e -> {
            double s = (System.nanoTime() - start) / 1e9;
            double duration = 0.42;
            if (s >= duration) {
                t.stop();
                c.setLocation(baseX, y);
                if (parent != null) parent.revalidate();
                return;
            }
            double decay = 1 - s / duration;
            int dx = (int) Math.round(Math.sin(s * 2 * Math.PI * 7) * 9 * decay * decay);
            c.setLocation(baseX + dx, y);
        });
        t.setCoalesce(true);
        t.start();
    }

    // =====================================================================
    // Error text: fades in over ~0.18 s instead of popping
    // =====================================================================
    static void fadeIn(JLabel label, Color to) {
        if (Motion.reduced()) {
            label.setForeground(to);
            return;
        }
        long start = System.nanoTime();
        label.setForeground(new Color(to.getRed(), to.getGreen(), to.getBlue(), 0));
        Timer t = new Timer(15, null);
        t.addActionListener(e -> {
            double p = Math.min(1, (System.nanoTime() - start) / 1e9 / 0.18);
            double eased = 1 - Math.pow(1 - p, 3);             // ease-out: visible at once, settles softly
            label.setForeground(new Color(to.getRed(), to.getGreen(), to.getBlue(), (int) Math.round(255 * eased)));
            if (p >= 1) t.stop();
        });
        t.setCoalesce(true);
        t.start();
    }

    // =====================================================================
    // Spinner: a fast-turning arc in the button while the server checks the password
    // =====================================================================
    static final class Spinner implements Icon {
        private final int size;
        private final Color color;
        private final Timer timer;
        private double angle;

        Spinner(JComponent owner, int size, Color color) {
            this.size = size;
            this.color = color;
            // one turn in 0.7 s: a quick spinner makes the wait feel shorter
            this.timer = new Timer(16, e -> {
                angle = (angle + 360 * 0.016 / 0.7) % 360;
                owner.repaint();
            });
            this.timer.setCoalesce(true);
        }

        void start() { if (!timer.isRunning()) timer.start(); }
        void stop() { timer.stop(); }

        @Override public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), 70));
            g2.drawOval(x + 1, y + 1, size - 3, size - 3);
            g2.setColor(color);
            g2.draw(new Arc2D.Double(x + 1, y + 1, size - 3, size - 3, -angle, 100, Arc2D.OPEN));
            g2.dispose();
        }

        @Override public int getIconWidth() { return size; }
        @Override public int getIconHeight() { return size; }
    }
}
